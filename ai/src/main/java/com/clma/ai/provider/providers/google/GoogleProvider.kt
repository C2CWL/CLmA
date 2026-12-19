package com.clma.ai.provider.providers.google

import android.content.Context
import android.util.Log
import com.clma.ai.core.MessageRole
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.core.TokenUsage
import com.clma.ai.provider.BuiltInTools
import com.clma.ai.provider.ImageGenerationParams
import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.Provider
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.provider.googleThinkingLevelName
import com.clma.ai.provider.googleUsesThinkingLevels
import com.clma.ai.provider.providers.PartGroup
import com.clma.ai.provider.providers.google.vertex.ServiceAccountTokenProvider
import com.clma.ai.provider.providers.groupPartsByToolBoundary
import com.clma.ai.provider.providers.openai.OpenAIMultimodalParts
import com.clma.ai.provider.stream.SseEvent
import com.clma.ai.registry.ModelRegistry
import com.clma.ai.ui.GoogleThoughtMetadata
import com.clma.ai.ui.ImageAspectRatio
import com.clma.ai.ui.ImageGenerationItem
import com.clma.ai.ui.MessageChunk
import com.clma.ai.ui.ServerToolMetadata
import com.clma.ai.ui.ServerToolProtocol
import com.clma.ai.ui.ServerToolStatus
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessageAnnotation
import com.clma.ai.ui.UIMessageChoice
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.metadataAs
import com.clma.ai.ui.toMetadata
import com.clma.ai.util.KeyRoulette
import com.clma.ai.util.RequestTooLargeException
import com.clma.ai.util.configureReferHeaders
import com.clma.ai.util.configureSessionHeaders
import com.clma.ai.util.encodeBase64
import com.clma.ai.util.json
import com.clma.ai.util.mergeCustomBody
import com.clma.ai.util.mergeCustomHeaders
import com.clma.ai.util.quotaException
import com.clma.ai.util.sanitizeForGeminiSchema
import com.clma.ai.util.stringSafe
import com.clma.ai.util.toHeaders
import com.clma.ai.util.toJsonRequestBody
import com.clma.ai.util.withHttpFailureMetadata
import com.clma.common.http.await
import com.clma.common.http.jsonPrimitiveOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.onFailure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.apache.commons.text.StringEscapeUtils
import kotlin.time.Clock
import kotlin.uuid.Uuid

private const val TAG = "GoogleProvider"

/**
 * Gemini 3 会校验回放的每个 functionCall 是否带 thoughtSignature，缺了就 400
 * (INVALID_ARGUMENT: Function call is missing a thought_signature in functionCall parts)，
 * 整条会话无法继续。历史里的 functionCall 未必带签名：别的模型/客户端生成的、导入的会话、
 * 文本解析出来的工具调用、以及压缩掉了带签名 thought part 的旧消息都可能是无签名的。
 * 这类"不是本模型生成"的调用，官方给的绕过值就是这个哨兵字符串。真实签名永远优先。
 */
private const val SKIP_THOUGHT_SIGNATURE = "skip_thought_signature_validator"

/**
 * Every category the generative-language API accepts on `safetySettings`.
 */
val GOOGLE_SAFETY_CATEGORIES = listOf(
    "HARM_CATEGORY_HARASSMENT",
    "HARM_CATEGORY_HATE_SPEECH",
    "HARM_CATEGORY_SEXUALLY_EXPLICIT",
    "HARM_CATEGORY_DANGEROUS_CONTENT",
    "HARM_CATEGORY_CIVIC_INTEGRITY",
)

/**
 * What Cloud Code Assist accepts, which is the same list minus civic integrity: sending that one
 * fails the whole request with a 400 naming the offending element, even though the error text
 * lists the category as allowed.
 */
val CODE_ASSIST_SAFETY_CATEGORIES =
    GOOGLE_SAFETY_CATEGORIES - "HARM_CATEGORY_CIVIC_INTEGRITY"

class GoogleProvider(private val client: OkHttpClient, context: Context? = null) : Provider<ProviderSetting.Google> {
    private val keyRoulette = if (context != null) KeyRoulette.lru(context) else KeyRoulette.default()
    private val interactions = GeminiInteractionsTransport(client)

    private suspend fun interactionsRequest(
        setting: ProviderSetting.Google,
        params: TextGenerationParams,
        messages: List<UIMessage>,
        stream: Boolean,
    ): Request {
        val url = buildUrl(setting.copy(baseUrl = setting.baseUrl.trimEnd('/')), "interactions")
        return transformRequest(
            setting,
            Request.Builder()
                .url(url)
                .headers(setting.mergeCustomHeaders(params.customHeaders))
                .header("Api-Revision", "2026-05-20")
                .post(buildInteractionsBody(messages, params, stream).toJsonRequestBody())
                .build(),
        )
    }
    private val serviceAccountTokenProvider by lazy {
        ServiceAccountTokenProvider(client)
    }

    private fun buildUrl(providerSetting: ProviderSetting.Google, path: String): HttpUrl {
        return if (!providerSetting.vertexAI) {
            "${providerSetting.baseUrl}/$path".toHttpUrl()
        } else if (providerSetting.useServiceAccount) {
            "https://aiplatform.googleapis.com/v1/projects/${providerSetting.projectId}/locations/${providerSetting.location}/$path".toHttpUrl()
        } else {
            "https://aiplatform.googleapis.com/v1/$path".toHttpUrl()
        }
    }

    private suspend fun transformRequest(
        providerSetting: ProviderSetting.Google,
        request: Request
    ): Request {
        return if (providerSetting.vertexAI && providerSetting.useServiceAccount) {
            val accessToken = serviceAccountTokenProvider.fetchAccessToken(
                serviceAccountEmail = providerSetting.serviceAccountEmail.trim(),
                privateKeyPem = StringEscapeUtils.unescapeJson(providerSetting.privateKey.trim()),
            )
            request.newBuilder()
                .addHeader("Authorization", "Bearer $accessToken")
                .build()
        } else {
            val key = keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())
            if (providerSetting.vertexAI) {
                request.newBuilder()
                    .url(request.url.newBuilder().addQueryParameter("key", key).build())
                    .build()
            } else {
                request.newBuilder()
                    .addHeader("x-goog-api-key", key)
                    .build()
            }
        }
    }

    override suspend fun listModels(providerSetting: ProviderSetting.Google): List<Model> =
        withContext(Dispatchers.IO) {
            val url = buildUrl(providerSetting = providerSetting, path = "models?pageSize=100")
            val request = transformRequest(
                providerSetting = providerSetting,
                request = Request.Builder()
                    .url(url)
                    .headers(providerSetting.mergeCustomHeaders())
                    .get()
                    .build()
            )
            val response = client.newCall(request).await()
            if (response.isSuccessful) {
                val body = response.body.string()
                Log.d(TAG, "listModels: $body")
                val bodyObject = json.parseToJsonElement(body).jsonObject
                val models = bodyObject["models"]?.jsonArray ?: return@withContext emptyList()

                models.mapNotNull {
                    val modelObject = it.jsonObject

                    // 忽略非chat/embedding模型
                    val supportedGenerationMethods =
                        modelObject["supportedGenerationMethods"]!!.jsonArray
                            .map { method -> method.jsonPrimitive.content }
                    if ("generateContent" !in supportedGenerationMethods && "embedContent" !in supportedGenerationMethods) {
                        return@mapNotNull null
                    }

                    val modelId = modelObject["name"]!!.jsonPrimitive.content.substringAfter("/")
                    Model(
                        modelId = modelId,
                        inputModalities = ModelRegistry.MODEL_INPUT_MODALITIES.getData(modelId),
                        displayName = modelObject["displayName"]!!.jsonPrimitive.content,
                        type = if ("generateContent" in supportedGenerationMethods) ModelType.CHAT else ModelType.EMBEDDING,
                        // `inputTokenLimit` is the window the API advertises for this model; without
                        // it the percent-based context features (reminder, auto compaction) have
                        // nothing to measure against.
                        advertisedContextLength = modelObject["inputTokenLimit"]
                            ?.jsonPrimitive
                            ?.intOrNull
                            ?.takeIf { it > 0 },
                    )
                }
            } else {
                emptyList()
            }
        }

    override suspend fun generateText(
        providerSetting: ProviderSetting.Google,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult = withContext(Dispatchers.IO) {
        if (providerSetting.useInteractionsApi && !providerSetting.vertexAI) {
            return@withContext interactions.generate(
                interactionsRequest(providerSetting, params, messages, false), params,
            )
        }
        val requestBody = buildCompletionRequestBody(messages, params)

        val url = buildUrl(
            providerSetting = providerSetting,
            path = if (providerSetting.vertexAI) {
                "publishers/google/models/${params.model.modelId}:generateContent"
            } else {
                "models/${params.model.modelId}:generateContent"
            }
        )

        val request = transformRequest(
            providerSetting = providerSetting,
            request = Request.Builder()
                .url(url)
                .headers(providerSetting.mergeCustomHeaders(params.customHeaders))
                .configureSessionHeaders(url.toString(), params.sessionId)
                .post(
                    requestBody.toJsonRequestBody()
                )
                .configureReferHeaders(providerSetting.baseUrl)
                .build()
        )

        val response = client.newCall(request).await()
        if (!response.isSuccessful) {
            val detail = response.body.string()
            val message = "Failed to get response: ${response.code} $detail"
            throw (response.quotaException(message, detail) ?: Exception(message)).apply {
                withHttpFailureMetadata(response, detail, enabled = params.captureQuotaRefusal)
            }
        }

        val bodyStr = response.body.string()
        val bodyJson = json.parseToJsonElement(bodyStr).jsonObject

        val candidate = bodyJson["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: error("No candidates in response")
        TextGenerationResult(
            id = Uuid.random().toString(),
            model = params.model.modelId,
            message = parseMessage(candidate),
            finishReason = candidate["finishReason"]?.jsonPrimitive?.contentOrNull,
            usage = parseUsageMeta(bodyJson["usageMetadata"] as? JsonObject),
        )
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.Google,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = if (providerSetting.useInteractionsApi && !providerSetting.vertexAI) {
        interactions.stream(params) { interactionsRequest(providerSetting, params, messages, true) }
    } else callbackFlow {
        val requestBody = buildCompletionRequestBody(messages, params)

        val url = buildUrl(
            providerSetting = providerSetting,
            path = if (providerSetting.vertexAI) {
                "publishers/google/models/${params.model.modelId}:streamGenerateContent"
            } else {
                "models/${params.model.modelId}:streamGenerateContent"
            }
        ).newBuilder().addQueryParameter("alt", "sse").build()

        val request = transformRequest(
            providerSetting = providerSetting,
            request = Request.Builder()
                .url(url)
                .headers(providerSetting.mergeCustomHeaders(params.customHeaders))
                .configureSessionHeaders(url.toString(), params.sessionId)
                .post(
                    requestBody.toJsonRequestBody()
                )
                .configureReferHeaders(providerSetting.baseUrl)
                .build()
        )

        val responseId = Uuid.random().toString()
        val decoder = GoogleStreamDecoder(responseId, params.model.modelId)

        fun sendChunks(chunks: Iterable<StreamChunk>) {
            chunks.forEach { chunk ->
                trySend(chunk).onFailure { e ->
                    Log.w(TAG, "onEvent: chunk dropped (${e?.javaClass?.simpleName})")
                }
            }
        }

        val listener = object : EventSourceListener() {
            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                try {
                    val result = decoder.accept(SseEvent(id = id, event = type, data = data))
                    sendChunks(result.chunks)
                    if (result.completed) close()
                } catch (e: IllegalStateException) {
                    // Deliberate stream termination raised by the decoder itself
                    // (e.g. a prompt-feedback block reason), not a parse failure.
                    Log.e(TAG, "Stream terminated: type=${e.javaClass.simpleName}")
                    close(e)
                } catch (e: Throwable) {
                    // A single malformed/unparseable chunk must not escape this callback:
                    // an uncaught exception here propagates through OkHttp's SSE reader and
                    // aborts the whole stream instead of just skipping this one line.
                    Log.w(TAG, "onEvent: skipping malformed chunk, type=${e.javaClass.simpleName}")
                }
            }

            override fun onFailure(
                eventSource: EventSource,
                t: Throwable?,
                response: Response?
            ) {
                if (response?.code == 413) {
                    close(RequestTooLargeException("Failed to get response: 413 Request too large"))
                    return
                }
                var exception = t
                var bodyStr: String? = null

                Log.w(TAG, "onFailure: type=${t?.javaClass?.simpleName} status=${response?.code}")

                try {
                    if (response != null && (t == null || response.code == 429)) {
                        bodyStr = response.body.stringSafe()
                        if (!bodyStr.isNullOrEmpty()) {
                            val bodyElement = json.parseToJsonElement(bodyStr)
                            Log.d(TAG, "onFailure: parsed error response")
                            if (bodyElement is JsonObject) {
                                exception = Exception(
                                    bodyElement["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
                                        ?: "unknown"
                                )
                            }
                        } else {
                            exception = Exception("Unknown error: ${response.code}")
                        }
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "onFailure: malformed error body, chars=${bodyStr.orEmpty().length}")
                    exception = e
                } finally {
                    val quota = response?.quotaException(exception?.message.orEmpty(), bodyStr)
                    val failure = quota ?: exception ?: Exception("Stream failed")
                    close(failure.withHttpFailureMetadata(response, bodyStr, enabled = params.captureQuotaRefusal))
                }
            }

            override fun onClosed(eventSource: EventSource) {
                println("[onClosed] 连接已关闭")
                sendChunks(decoder.onClosed())
                close()
            }
        }

        val eventSource = EventSources.createFactory(client)
                .newEventSource(request, listener)

        awaitClose {
            println("[awaitClose] 关闭eventSource")
            eventSource.cancel()
        }
        // trySend 在缓冲满时会静默丢弃 delta，导致回复中间缺字 (#1295)，因此缓冲必须无界
    }.buffer(Channel.UNLIMITED).flowOn(Dispatchers.IO)

    /**
     * Map one decoded `streamGenerateContent` payload onto a [MessageChunk], or null when it
     * carries no candidates yet.
     *
     * Public alongside [buildCompletionRequestBody] so the Cloud Code Assist transport can reuse
     * the Gemini wire format it wraps: that API takes the same request body under a `request` key
     * and returns the same candidates under a `response` key, so a second copy of the part
     * decoding would only give the two transports room to drift apart.
     */
    fun parseStreamCandidates(jsonData: JsonObject, model: Model): MessageChunk? {
        val candidates = jsonData["candidates"]?.jsonArray ?: return null
        if (candidates.isEmpty()) return null
        return MessageChunk(
            id = Uuid.random().toString(),
            model = model.modelId,
            choices = candidates.mapIndexed { index, candidate ->
                val candidateObj = candidate.jsonObject
                val content = candidateObj["content"]?.jsonObject
                val groundingMetadata = candidateObj["groundingMetadata"]?.jsonObject
                val finishReason = candidateObj["finishReason"]?.jsonPrimitive?.contentOrNull

                val message = content?.let {
                    parseMessage(buildJsonObject {
                        put("role", JsonPrimitive("model"))
                        put("content", it)
                        groundingMetadata?.let { groundingMetadata ->
                            put("groundingMetadata", groundingMetadata)
                        }
                    })
                }

                UIMessageChoice(
                    index = index,
                    delta = message,
                    message = null,
                    finishReason = finishReason
                )
            },
            usage = parseUsageMeta(jsonData["usageMetadata"] as? JsonObject)
        )
    }

    fun buildCompletionRequestBody(
        messages: List<UIMessage>,
        params: TextGenerationParams,
        safetyCategories: List<String> = GOOGLE_SAFETY_CATEGORIES,
    ): JsonObject = buildJsonObject {
        // System message if available
        val systemMessage = messages.firstOrNull { it.role == MessageRole.SYSTEM }
        if (systemMessage != null && !params.model.outputModalities.contains(Modality.IMAGE)) {
            put("systemInstruction", buildJsonObject {
                putJsonArray("parts") {
                    add(buildJsonObject {
                        put(
                            "text",
                            systemMessage.parts.filterIsInstance<UIMessagePart.Text>()
                                .filter { it.text.isNotEmpty() }
                                .joinToString("\n") { it.text })
                    })
                }
            })
        }

        // Generation config
        put("generationConfig", buildJsonObject {
            if (params.temperature != null) put("temperature", params.temperature)
            if (params.topP != null) put("topP", params.topP)
            if (params.maxTokens != null) put("maxOutputTokens", params.maxTokens)
            if (params.model.outputModalities.contains(Modality.IMAGE)) {
                put("responseModalities", buildJsonArray {
                    add(JsonPrimitive("TEXT"))
                    add(JsonPrimitive("IMAGE"))
                })
            }
            if (params.model.abilities.contains(ModelAbility.REASONING)) {
                put("thinkingConfig", buildJsonObject {
                    put("includeThoughts", true)

                    val modelId = params.model.modelId
                    if (googleUsesThinkingLevels(modelId)) {
                        googleThinkingLevelName(modelId, params.reasoningLevel)?.let { put("thinkingLevel", it) }
                    } else {
                        val isGemini25Pro = modelId.contains(Regex("2\\.5.*pro", RegexOption.IGNORE_CASE))
                        when (params.reasoningLevel) {
                            ReasoningLevel.AUTO -> {}
                            ReasoningLevel.OFF -> if (!isGemini25Pro) {
                                put("thinkingBudget", 0)
                                put("includeThoughts", false)
                            }
                            else -> put("thinkingBudget", params.reasoningLevel.budgetTokens)
                        }
                    }
                })
            }
        })

        // Contents (user messages)
        put(
            "contents",
            buildContents(
                messages,
                // Cloud Code Assist fronts Anthropic models too (gemini-claude-*-thinking) and
                // validates their replayed history with the same rule, so they need the sentinel
                // as well; 老 Gemini 模型不认这个字段，别乱塞。
                requireThoughtSignatures = requiresThoughtSignatures(params.model.modelId),
            )
        )

        // Client function tools and model built-in tools share the same array.
        val useFunctionTools =
            params.tools.isNotEmpty() && params.model.abilities.contains(ModelAbility.TOOL)
        val useBuiltInTools = params.model.tools.any {
            it == BuiltInTools.Search || it == BuiltInTools.UrlContext
        }
        if (useFunctionTools || useBuiltInTools) {
            put("tools", buildJsonArray {
                if (useFunctionTools) {
                    add(buildJsonObject {
                        put("functionDeclarations", buildJsonArray {
                            params.tools.forEach { tool ->
                                add(buildJsonObject {
                                    put("name", JsonPrimitive(tool.name))
                                    put("description", JsonPrimitive(tool.description))
                                    val parameters = tool.parameters()
                                    if (parameters != null) {
                                        put(
                                            key = "parameters",
                                            element = json.encodeToJsonElement(parameters)
                                                .sanitizeForGeminiSchema()
                                        )
                                    }
                                })
                            }
                        })
                    })
                }
                if (useBuiltInTools) {
                    params.model.tools.forEach { builtInTool ->
                        when (builtInTool) {
                            BuiltInTools.Search -> {
                                add(buildJsonObject {
                                    put("googleSearch", buildJsonObject {})
                                })
                            }

                            BuiltInTools.UrlContext -> {
                                add(buildJsonObject {
                                    put("urlContext", buildJsonObject {})
                                })
                            }

                            else -> {}
                        }
                    }
                }
            })
        }
        if (useFunctionTools && useBuiltInTools) {
            put("toolConfig", buildJsonObject {
                put("includeServerSideToolInvocations", true)
            })
        }

        // Safety Settings
        putJsonArray("safetySettings") {
            safetyCategories.forEach { category ->
                add(buildJsonObject {
                    put("category", category)
                    put("threshold", "OFF")
                })
            }
        }
    }.mergeCustomBody(params.customBody)

    private fun commonRoleToGoogleRole(role: MessageRole): String {
        return when (role) {
            MessageRole.USER -> "user"
            MessageRole.SYSTEM -> "system"
            MessageRole.ASSISTANT -> "model"
            MessageRole.TOOL -> "user" // google api中, tool结果是用户role发送的
        }
    }

    private fun googleRoleToCommonRole(role: String): MessageRole {
        return when (role) {
            "user" -> MessageRole.USER
            "system" -> MessageRole.SYSTEM
            "model" -> MessageRole.ASSISTANT
            else -> error("Unknown role $role")
        }
    }

    private fun parseMessage(message: JsonObject): UIMessage {
        val role = googleRoleToCommonRole(
            message["role"]?.jsonPrimitive?.contentOrNull ?: "model"
        )
        val content = message["content"]?.jsonObject ?: error("No content")
        val parts = parseMessageParts(content["parts"]?.jsonArray)

        val groundingMetadata = message["groundingMetadata"]?.jsonObject
        Log.i(TAG, "parseMessage: $groundingMetadata")
        val annotations = parseSearchGroundingMetadata(groundingMetadata)

        return UIMessage(
            role = role,
            parts = parts,
            annotations = annotations
        )
    }

    private fun parseSearchGroundingMetadata(jsonObject: JsonObject?): List<UIMessageAnnotation> {
        if (jsonObject == null) return emptyList()
        val groundingChunks = jsonObject["groundingChunks"]?.jsonArray ?: emptyList()
        val chunks = groundingChunks.mapNotNull { chunk ->
            val web = chunk.jsonObject["web"]?.jsonObject ?: return@mapNotNull null
            val uri = web["uri"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val title = web["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            UIMessageAnnotation.UrlCitation(
                title = title,
                url = uri
            )
        }
        Log.i(TAG, "parseSearchGroundingMetadata: chunks=${chunks.size}")
        return chunks
    }

    private fun parseMessageParts(parts: JsonArray?): List<UIMessagePart> = buildList {
        parts.orEmpty().forEachIndexed { index, element ->
            val part = parseMessagePart(element.jsonObject, index) ?: return@forEachIndexed
            if (part !is UIMessagePart.ServerTool) {
                add(part)
                return@forEachIndexed
            }

            val existingIndex = indexOfFirst {
                it is UIMessagePart.ServerTool && it.toolCallId == part.toolCallId
            }
            if (existingIndex < 0) {
                add(part)
            } else {
                val existing = get(existingIndex) as UIMessagePart.ServerTool
                set(
                    existingIndex, existing.copy(
                        toolName = part.toolName.ifBlank { existing.toolName },
                        input = part.input ?: existing.input,
                        output = part.output ?: existing.output,
                        status = if (part.isFinished) part.status else existing.status,
                        metadata = mergeGoogleMetadata(existing.metadata, part.metadata),
                    )
                )
            }
        }
    }

    private fun parseMessagePart(jsonObject: JsonObject, index: Int): UIMessagePart? {
        return when {
            jsonObject.containsKey("text") -> {
                val thought = jsonObject["thought"]?.jsonPrimitive?.booleanOrNull ?: false
                val text = jsonObject["text"]?.jsonPrimitive?.content ?: ""
                if (thought) UIMessagePart.Reasoning(
                    reasoning = text,
                    createdAt = Clock.System.now(),
                    finishedAt = null,
                    metadata = jsonObject.toGoogleThoughtMetadata(),
                ) else UIMessagePart.Text(
                    text = text,
                    metadata = jsonObject.toGoogleThoughtMetadata(),
                )
            }

            jsonObject.containsKey("functionCall") -> {
                val functionCall = jsonObject["functionCall"]!!.jsonObject
                val toolCallId = functionCall["id"]?.jsonPrimitive?.contentOrNull
                    ?: Uuid.random().toString()
                UIMessagePart.Tool(
                    toolCallId = toolCallId,
                    toolName = functionCall["name"]!!.jsonPrimitive.content,
                    input = json.encodeToString(functionCall["args"]),
                    output = emptyList(),
                    metadata = GoogleThoughtMetadata(
                        thoughtSignature = jsonObject["thoughtSignature"]?.jsonPrimitive?.contentOrNull,
                    ).toMetadata()
                )
            }

            jsonObject.containsKey("toolCall") -> {
                val toolCall = jsonObject["toolCall"]!!.jsonObject
                UIMessagePart.ServerTool(
                    toolCallId = toolCall["id"]?.jsonPrimitive?.contentOrNull
                        ?: Uuid.random().toString(),
                    toolName = toolCall["toolType"]?.jsonPrimitive?.contentOrNull ?: "",
                    input = toolCall["args"],
                    status = ServerToolStatus.IN_PROGRESS,
                    metadata = ServerToolMetadata(
                        protocol = ServerToolProtocol.GOOGLE_GENERATE_CONTENT,
                        call = jsonObject,
                        callIndex = index,
                    ).toMetadata(),
                )
            }

            jsonObject.containsKey("toolResponse") -> {
                val toolResponse = jsonObject["toolResponse"]!!.jsonObject
                UIMessagePart.ServerTool(
                    toolCallId = toolResponse["id"]?.jsonPrimitive?.contentOrNull
                        ?: Uuid.random().toString(),
                    toolName = toolResponse["toolType"]?.jsonPrimitive?.contentOrNull ?: "",
                    output = toolResponse["response"],
                    status = ServerToolStatus.COMPLETED,
                    metadata = ServerToolMetadata(
                        protocol = ServerToolProtocol.GOOGLE_GENERATE_CONTENT,
                        result = jsonObject,
                        resultIndex = index,
                    ).toMetadata(),
                )
            }

            jsonObject.containsKey("inlineData") -> {
                val inlineData = jsonObject["inlineData"]!!.jsonObject
                val mime = inlineData["mimeType"]?.jsonPrimitive?.content ?: "image/png"
                val data = inlineData["data"]?.jsonPrimitive?.content ?: ""
                val thought = jsonObject["thought"]?.jsonPrimitive?.booleanOrNull ?: false
                val thoughtSignature = jsonObject["thoughtSignature"]?.jsonPrimitive?.contentOrNull
                require(mime.startsWith("image/")) {
                    "Only image mime type is supported"
                }
                // 如果是思考过程中的草稿图，直接忽略
                if (thought) {
                    return UIMessagePart.Reasoning(
                        reasoning = "[Draft Image]\n",
                        createdAt = Clock.System.now(),
                        finishedAt = null
                    )
                }
                UIMessagePart.Image(
                    // Every other producer/consumer in this codebase (Base64ImageToLocalFileTransformer,
                    // FileEncoder.encodeBase64, etc.) expects a proper data URL, not a bare payload -
                    // see issue #37.
                    url = "data:$mime;base64,$data",
                    metadata = GoogleThoughtMetadata(thoughtSignature = thoughtSignature)
                        .takeIf { thoughtSignature != null }
                        ?.toMetadata()
                )
            }

            else -> {
                Log.w(TAG, "parseMessagePart: skipping unrecognized part, keys=${jsonObject.keys}")
                null
            }
        }
    }

    /**
     * Whether a replayed `functionCall` has to carry a `thoughtSignature`.
     *
     * Cloud Code Assist validates every replayed functionCall the same way, regardless of which
     * model it fronts: an unsigned call fails the whole turn with 400 "Function call is missing a
     * thought_signature in functionCall parts". That covers Gemini 3 and later, the Claude models
     * fronted as `gemini-claude-*`, and anything the registry does not know yet. Claude has no
     * signatures of its own, which is why those calls take [SKIP_THOUGHT_SIGNATURE].
     *
     * Only the older Gemini models reject the field, so the rule is inverted: every model gets the
     * sentinel except Gemini 2.5 and earlier. A real signature still wins over the sentinel.
     */
    private fun requiresThoughtSignatures(modelId: String): Boolean =
        !isLegacyGeminiWithoutThoughtSignatures(modelId)

    /** Gemini 2.5 and everything before it do not accept `thoughtSignature` at all. */
    private fun isLegacyGeminiWithoutThoughtSignatures(modelId: String): Boolean {
        if (!modelId.startsWith("gemini-", ignoreCase = true)) return false
        val generation = modelId.removePrefix("gemini-").removePrefix("Gemini-")
            .takeWhile { it.isDigit() }
            .toIntOrNull()
        return generation != null && generation < 3
    }

    private fun buildContents(
        messages: List<UIMessage>,
        requireThoughtSignatures: Boolean,
    ): JsonArray {
        return buildJsonArray {
            messages
                .filter { it.role != MessageRole.SYSTEM && it.isValidToUpload() }
                .forEach { message ->
                    if (message.role == MessageRole.ASSISTANT) {
                        addModelMessage(message, requireThoughtSignatures)
                    } else {
                        addUserMessage(message, requireThoughtSignatures)
                    }
                }
        }
    }

    private fun JsonArrayBuilder.addModelMessage(
        message: UIMessage,
        requireThoughtSignatures: Boolean,
    ) {
        val groups = groupPartsByToolBoundary(message.parts)
        val partsBuffer = mutableListOf<JsonObject>()
        // Forward thoughtSignature from any preceding Reasoning part to the next Tool
        // part that doesn't already carry one. Gemini emits the signature on the thought
        // (text + thought=true), but Reasoning parts are not sent back to Gemini in
        // continuation requests — without forwarding, the next functionCall arrives
        // unsigned and Gemini rejects with "Function call is missing a thought_signature
        // in functionCall parts". Tracked across the message's parts list so cross-chunk
        // streaming (thought in chunk N, functionCall in chunk N+1) still attaches the
        // signature when the assistant message is finally serialized.
        var carriedSig: String? = null

        for (group in groups) {
            when (group) {
                is PartGroup.Content -> {
                    // Track most recent reasoning signature for the next tool group.
                    group.parts.forEach { part ->
                        if (part is UIMessagePart.Reasoning) {
                            part.metadataAs<GoogleThoughtMetadata>()?.thoughtSignature
                                ?.takeIf { it.isNotBlank() }
                                ?.let { carriedSig = it }
                        }
                    }
                    group.parts.flatMap { it.toGoogleParts(requireThoughtSignatures) }
                        .forEach { partsBuffer.add(it) }
                }

                is PartGroup.Tools -> {
                    // 添加 functionCall 到 parts 缓冲
                    group.tools.forEach { tool ->
                        val effective = if (
                            tool.metadataAs<GoogleThoughtMetadata>()?.thoughtSignature.isNullOrBlank()
                            && carriedSig != null
                        ) {
                            tool.copy(metadata = GoogleThoughtMetadata(thoughtSignature = carriedSig).toMetadata())
                        } else tool
                        partsBuffer.add(effective.toFunctionCallPart(requireThoughtSignatures))
                    }
                    carriedSig = null  // consumed by this tool group

                    // 输出 model 消息 (skip if every part dropped - an empty "parts" array is an
                    // invalid Google payload, matching the guard on the tail flush below)
                    if (partsBuffer.isNotEmpty()) {
                        add(buildJsonObject {
                            put("role", "model")
                            putJsonArray("parts") { partsBuffer.forEach { add(it) } }
                        })
                    }
                    partsBuffer.clear()

                    // 紧跟 functionResponse
                    add(buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            group.tools.forEach { add(it.toFunctionResponsePart()) }
                        }
                    })
                }
            }
        }

        // 输出剩余内容
        if (partsBuffer.isNotEmpty()) {
            add(buildJsonObject {
                put("role", "model")
                putJsonArray("parts") { partsBuffer.forEach { add(it) } }
            })
        }
    }

    private fun JsonArrayBuilder.addUserMessage(
        message: UIMessage,
        requireThoughtSignatures: Boolean,
    ) {
        val parts = message.parts.flatMap { it.toGoogleParts(requireThoughtSignatures) }
        // Skip the turn entirely if every part was dropped (e.g. an unencodable image) - an
        // empty "parts" array is an invalid Google payload.
        if (parts.isEmpty()) return
        add(buildJsonObject {
            put("role", commonRoleToGoogleRole(message.role))
            putJsonArray("parts") { parts.forEach { add(it) } }
        })
    }

    private fun UIMessagePart.toGoogleParts(requireThoughtSignatures: Boolean): List<JsonObject> = when (this) {
        is UIMessagePart.ServerTool -> toGoogleServerToolParts()
        else -> listOfNotNull(toGooglePart())
    }

    private fun UIMessagePart.toGooglePart(): JsonObject? = when (this) {
        is UIMessagePart.Text -> {
            val thoughtSignature = metadataAs<GoogleThoughtMetadata>()?.thoughtSignature
            buildJsonObject {
                put("text", text)
                thoughtSignature?.let { put("thoughtSignature", it) }
            }
        }

        is UIMessagePart.Reasoning -> {
            // A replayed thought part must carry its signature or not be sent at all. Cloud Code
            // Assist fronts Anthropic models (gemini-claude-*-thinking) and translates this wire
            // format into an Anthropic Messages request, where every replayed `thinking` block is
            // signature-checked: an unsigned one fails the whole turn with
            // 400 "messages.N.content.0.thinking.signature: Field required". Gemini 3 wants the
            // signature beside the thought for the same reason (see carriedSig below), so an
            // unsigned thought part is never useful on either side - and the thought text alone is
            // not context the model needs. Same rule ClaudeProvider applies to its own thinking
            // blocks: drop what cannot be replayed verbatim (#194).
            val thoughtSignature = metadataAs<GoogleThoughtMetadata>()?.thoughtSignature
                ?.takeIf { it.isNotBlank() }
            thoughtSignature?.let {
                buildJsonObject {
                    put("text", reasoning)
                    put("thought", true)
                    put("thoughtSignature", it)
                }
            }
        }

        is UIMessagePart.Image -> {
            val result = encodeBase64(false)
            if (result.isFailure) {
                logDroppedPart("Image", url)
            }
            result.getOrNull()?.let { encoded ->
                buildJsonObject {
                    put("inlineData", buildJsonObject {
                        put("mimeType", encoded.mimeType)
                        put("data", encoded.base64)
                    })
                    metadataAs<GoogleThoughtMetadata>()?.thoughtSignature?.let {
                        put("thoughtSignature", it)
                    }
                }
            }
        }

        is UIMessagePart.Video -> {
            val result = encodeBase64(false)
            if (result.isFailure) {
                logDroppedPart("Video", url)
            }
            result.getOrNull()?.let { base64Data ->
                buildJsonObject {
                    put("inlineData", buildJsonObject {
                        put("mimeType", when (OpenAIMultimodalParts.extensionOf(url)) {
                        "mov" -> "video/mov"
                        "avi" -> "video/avi"
                        "wmv" -> "video/wmv"
                        "m4v" -> "video/mp4"
                        else -> OpenAIMultimodalParts.videoMimeType(url) ?: "video/mp4"
                    })
                        put("data", base64Data)
                    })
                }
            }
        }

        is UIMessagePart.Audio -> {
            val result = encodeBase64(false)
            if (result.isFailure) {
                logDroppedPart("Audio", url)
            }
            result.getOrNull()?.let { base64Data ->
                buildJsonObject {
                    put("inlineData", buildJsonObject {
                        put("mimeType", when (OpenAIMultimodalParts.audioFormatOf(url)) {
                        "m4a" -> "audio/m4a"
                        "mp3" -> "audio/mp3"
                        else -> OpenAIMultimodalParts.audioMimeType(url)
                    })
                        put("data", base64Data)
                    })
                }
            }
        }

        else -> null
    }

    // Never log the payload itself - only the part type and the url scheme - so this stays safe
    // even though the caller passes a base64 payload's URL.
    private fun logDroppedPart(partType: String, url: String) {
        val scheme = url.substringBefore(':', missingDelimiterValue = "none")
        Log.w(TAG, "toGooglePart: dropping unencodable $partType part, url scheme=$scheme")
    }

    private fun UIMessagePart.Tool.toFunctionCallPart(requireThoughtSignature: Boolean) = buildJsonObject {
        put("functionCall", buildJsonObject {
            if (toolCallId.isNotBlank()) {
                put("id", toolCallId)
            }
            put("name", toolName)
            // redactSecrets: password / private_key / token 等不得回灌给云端模型。
            put("args", com.clma.ai.util.redactSecrets(inputAsJsonObject()))
            put("id", toolCallId)
        })
        // 真实签名优先；没有签名（别处生成/导入/文本解析出来的调用）时，Gemini 3 只接受哨兵值。
        val thoughtSignature = metadataAs<GoogleThoughtMetadata>()?.thoughtSignature
            ?.takeIf { it.isNotBlank() }
            ?: SKIP_THOUGHT_SIGNATURE.takeIf { requireThoughtSignature }
        thoughtSignature?.let { put("thoughtSignature", it) }
    }

    private fun UIMessagePart.Tool.toFunctionResponsePart() = buildJsonObject {
            put("functionResponse", buildJsonObject {
                if (toolCallId.isNotBlank()) {
                    put("id", toolCallId)
                }
                put("name", toolName)
                put("id", toolCallId)

                // 1. 拆分出纯文本部分
                val textParts = output.filterIsInstance<UIMessagePart.Text>()
                
                // 2. 提取所有的多模态(图片/视频/音频)，并直接转为 Google 要求的格式
                // 过滤出最终包含 inlineData 的数据块
                val mediaGoogleParts = output
                    .filter { it !is UIMessagePart.Text }
                    .mapNotNull { it.toGooglePart() }
                    .filter { it.containsKey("inlineData") } 

                // 3. 构建给模型看的结构化 response 节点
                put("response", buildJsonObject {
                    // 处理文本结果
                    if (textParts.isNotEmpty()) {
                        put(
                            "result", 
                            textParts.joinToString("\n") { it.text }
                        )
                    } else if (mediaGoogleParts.isEmpty()) {
                        // 如果工具啥都没返回，给个兜底成功状态
                        put("result", " ")
                    }

                    // 处理媒体数据（图片、音频、视频），打上 $ref 标签
                    mediaGoogleParts.forEachIndexed { index, _ ->
                        val refName = "media_ref_$index"
                        put(refName, buildJsonObject {
                            put("\$ref", refName)
                        })
                    }
                })

                // 4. 将真实的 Base64 多媒体数据挂载到 parts 中，并建立指针绑定
                if (mediaGoogleParts.isNotEmpty()) {
                    putJsonArray("parts") {
                        mediaGoogleParts.forEachIndexed { index, googlePart ->
                            val refName = "media_ref_$index"
                            val inlineData = googlePart["inlineData"]!!.jsonObject

                            add(buildJsonObject {
                                // 重新组装 inlineData，并在内部注入 displayName
                                put("inlineData", buildJsonObject {
                                    // 复制原有的 mimeType 和 data
                                    inlineData.forEach { (k, v) -> put(k, v) }
                                    // 添加能够让 $ref 认出它的唯一名称
                                    put("displayName", refName)
                                })
                                
                                // 保留可能存在的其他字段
                                googlePart.forEach { (k, v) ->
                                    if (k != "inlineData") put(k, v)
                                }
                            })
                        }
                    }
                }
            })
        }

    private fun UIMessagePart.ServerTool.toGoogleServerToolParts(): List<JsonObject> {
        val metadata = metadataAs<ServerToolMetadata>()
        val protocol = metadata?.protocol
        if (protocol != null && protocol != ServerToolProtocol.GOOGLE_GENERATE_CONTENT) {
            return emptyList()
        }

        return buildList {
            metadata?.call?.let(::add)
            metadata?.result?.let(::add)
        }
    }

    private fun JsonObject.toGoogleThoughtMetadata() =
        this["thoughtSignature"]?.jsonPrimitive?.contentOrNull?.let {
            GoogleThoughtMetadata(thoughtSignature = it).toMetadata()
        }

    private fun mergeGoogleMetadata(first: JsonObject?, second: JsonObject?): JsonObject? = when {
        first == null -> second
        second == null -> first
        else -> JsonObject(first + second)
    }

    private fun parseUsageMeta(jsonObject: JsonObject?): TokenUsage? {
        if (jsonObject == null) {
            return null
        }
        val promptTokens = jsonObject["promptTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val thoughtTokens = jsonObject["thoughtsTokenCount"]?.jsonPrimitiveOrNull?.intOrNull
        val cachedTokens = jsonObject["cachedContentTokenCount"]?.jsonPrimitiveOrNull?.intOrNull
        val candidatesTokens = jsonObject["candidatesTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val totalTokens = jsonObject["totalTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        return TokenUsage(
            promptTokens = promptTokens,
            completionTokens = candidatesTokens + (thoughtTokens ?: 0),
            totalTokens = totalTokens,
            cachedTokens = cachedTokens ?: 0,
            // P2-11b: presence-based provenance, so an absent field is not read as a zero.
            cachedTokensReported = cachedTokens != null,
            reasoningTokens = thoughtTokens
        )
    }

    override suspend fun generateImage(
        providerSetting: ProviderSetting,
        params: ImageGenerationParams
    ): Flow<ImageGenerationItem> = flow {
        require(providerSetting is ProviderSetting.Google) {
            "Expected Google provider setting"
        }

        val items = withContext(Dispatchers.IO) {
            val requestBody = buildJsonObject {
                putJsonArray("instances") {
                    add(buildJsonObject {
                        put("prompt", params.prompt)
                    })
                }
                putJsonObject("parameters") {
                    put("sampleCount", params.numOfImages)
                    put(
                        "aspectRatio", when (params.aspectRatio) {
                            ImageAspectRatio.SQUARE -> "1:1"
                            ImageAspectRatio.LANDSCAPE -> "16:9"
                            ImageAspectRatio.PORTRAIT -> "9:16"
                        }
                    )
                }
            }.mergeCustomBody(params.customBody)

            val url = buildUrl(
                providerSetting = providerSetting,
                path = if (providerSetting.vertexAI) {
                    "publishers/google/models/${params.model.modelId}:predict"
                } else {
                    "models/${params.model.modelId}:predict"
                }
            )

            val request = transformRequest(
                providerSetting = providerSetting,
                request = Request.Builder()
                    .url(url)
                    .headers(params.customHeaders.toHeaders())
                    .post(
                        json.encodeToString(requestBody).toRequestBody("application/json".toMediaType())
                    )
                    .configureReferHeaders(providerSetting.baseUrl)
                    .build()
            )

            val response = client.newCall(request).await()
            if (!response.isSuccessful) {
                throw checkNotNull(IllegalStateException("Failed to generate image: ${response.code} ${response.body.string()}").withHttpFailureMetadata(response))
            }

            val bodyStr = response.body.string()
            val bodyJson = json.parseToJsonElement(bodyStr).jsonObject

            val predictions = bodyJson["predictions"]?.jsonArray ?: error("No predictions in response")

            predictions.mapNotNull { prediction ->
                val predictionObj = prediction.jsonObject
                val bytesBase64Encoded = predictionObj["bytesBase64Encoded"]?.jsonPrimitive?.contentOrNull

                if (bytesBase64Encoded != null) {
                    ImageGenerationItem(
                        data = bytesBase64Encoded,
                        mimeType = "image/png"
                    )
                } else {
                    null
                }
            }
        }

        if (items.isEmpty()) error("No images in response (the model may have refused the prompt).")

        items.forEach { item ->
            emit(item)
        }
    }
}
