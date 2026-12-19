package com.clma.ai.provider.providers.openai

import android.util.Log
import com.clma.ai.core.MessageRole
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.core.TokenUsage
import com.clma.ai.core.InputSchema
import com.clma.ai.provider.BuiltInTools
import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.NativeResponsesCompactionRequest
import com.clma.ai.provider.NativeResponsesCompactionResult
import com.clma.ai.provider.NativeResponsesContext
import com.clma.ai.provider.nativeResponsesCompactionRoute
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.supportsNativeResponsesCacheLayout
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.provider.providers.PartGroup
import com.clma.ai.provider.providers.groupPartsByToolBoundary
import com.clma.ai.provider.stream.SseEvent
import com.clma.ai.registry.ModelRegistry
import com.clma.ai.ui.OpenAIReasoningMetadata
import com.clma.ai.ui.ReasoningType
import com.clma.ai.ui.ServerToolMetadata
import com.clma.ai.ui.ServerToolProtocol
import com.clma.ai.ui.ServerToolStatus
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.metadataAs
import com.clma.ai.ui.toMetadata
import com.clma.ai.util.HttpFailureMetadata
import com.clma.ai.util.KeyRoulette
import com.clma.ai.util.RequestTooLargeException
import com.clma.ai.util.configureReferHeaders
import com.clma.ai.util.configureSessionHeaders
import com.clma.ai.util.encodeBase64
import com.clma.ai.util.json
import com.clma.ai.util.mergeCustomBody
import com.clma.ai.util.mergeCustomHeaders
import com.clma.ai.util.parseErrorDetail
import com.clma.ai.util.quotaException
import com.clma.ai.util.stringSafe
import com.clma.ai.util.toHeaders
import com.clma.ai.util.toJsonRequestBody
import com.clma.ai.util.withHttpFailureMetadata
import com.clma.common.http.await
import com.clma.common.http.jsonObjectOrNull
import com.clma.common.http.jsonPrimitiveOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.onFailure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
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
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Clock

private const val TAG = "ResponseAPI"
private val USER_CANCELLATION_MARKERS = listOf(
    "canceled by user",
    "cancelled by user",
    "user_canceled",
    "user_cancelled",
)

private fun isCancellationFailure(failure: Throwable): Boolean =
    generateSequence(failure) { it.cause }
        .take(8)
        .any { cause ->
            cause is CancellationException ||
                USER_CANCELLATION_MARKERS.any { marker ->
                    cause.message?.contains(marker, ignoreCase = true) == true
                }
        }

/**
 * A transport failure from a Response API stream. The output marker protects callers from
 * replaying a request after text or a tool call has already reached the conversation.
 */
internal class ResponseStreamFailureException(
    val receivedMeaningfulOutput: Boolean,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * A provider-side Response API error delivered as an SSE event. These errors are already a
 * complete business response, so replaying the exact same request is both noisy and harmful
 * (a context-length error, for example, can never succeed without changing the input).
 */
class ResponseStreamErrorException(
    val code: String?,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

private fun JsonObject.responseErrorObject(): JsonObject? =
    this["error"]?.jsonObject
        ?: this["response"]?.jsonObject?.get("error")?.jsonObject

private fun JsonObject.responseErrorText(name: String): String? = runCatching {
    this[name]?.jsonPrimitive?.contentOrNull
        ?: this["response"]?.jsonObject?.get(name)?.jsonPrimitive?.contentOrNull
        ?: this.responseErrorObject()?.get(name)?.jsonPrimitive?.contentOrNull
}.getOrNull()?.takeIf { it.isNotBlank() }

/** Convert `error`/`response.failed` SSE payloads into a useful, non-retryable exception. */
internal fun parseResponseStreamError(
    payload: JsonObject,
    eventType: String?,
    captureQuotaRefusal: Boolean = false,
    outputStarted: Boolean = false,
): ResponseStreamErrorException {
    val code = payload.responseErrorText("code")
    val message = runCatching {
        val error = payload["error"] ?: payload["response"]?.jsonObject?.get("error")
        error?.parseErrorDetail()?.message
    }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: payload.responseErrorText("message")
        ?: code
        ?: "unknown provider error"
    val eventLabel = eventType?.takeIf { it.isNotBlank() } ?: "error"
    val detail = buildString {
        append("Response API $eventLabel")
        if (code != null && !message.contains(code, ignoreCase = true)) {
            append(" [$code]")
        }
        append(": ")
        append(message)
    }
    return ResponseStreamErrorException(code = code, message = detail).apply {
        if (captureQuotaRefusal) {
            addSuppressed(HttpFailureMetadata(200, null, emptyList(), payload.toString().take(8_192), outputStarted))
        }
    }
}

internal fun shouldRetryResponseStream(
    failure: Throwable,
    retryAttempt: Long,
    maxRetries: Int,
): Boolean {
    if (retryAttempt >= maxRetries.coerceAtLeast(0).toLong()) return false
    if (failure is ResponseStreamErrorException) return false
    // Some gateways return the context error as a non-2xx response body instead of an SSE
    // event. Preserve the error for ChatService's compaction path and never replay it blindly.
    if (generateSequence(failure) { it.cause }.take(8).any { cause ->
            val text = (cause.message.orEmpty() + " " + cause.toString())
                .lowercase()
                .replace('_', ' ')
            "context length exceeded" in text ||
                "context_length_exceeded" in text ||
                "maximum context length" in text
        }) {
        return false
    }
    if ((failure as? ResponseStreamFailureException)?.receivedMeaningfulOutput == true) {
        return false
    }
    // Response API can surface HTTP, decoding, callback, and other provider failures using
    // different exception types. Retry every failure except cancellation requested by the user
    // (or cancellation propagated from the parent coroutine).
    return !isCancellationFailure(failure)
}

// Same wording ChatCompletionsAPI uses when downgrading an image to text for a
// model without image input support; reused here for consistency.
private const val IMAGE_UNSUPPORTED_PLACEHOLDER =
    "[Image output omitted: current model does not support image input]"

fun supportsResponseAudioVideo(baseUrl: String, host: String, modelId: String): Boolean =
    host == "openrouter.ai" || (isDashScopeBaseUrl(baseUrl) &&
        (modelId == "qwen3.8-omni-flash" || modelId.startsWith("qwen3.8-omni-flash-20")))

class ResponseAPI(
    private val client: OkHttpClient,
    private val keyRoulette: KeyRoulette = KeyRoulette.default()
) : OpenAIImpl {
    // The saved window is bound to this connection. Never follow a redirect with it.
    private val nativeClient by lazy { client.newBuilder().followRedirects(false).followSslRedirects(false).build() }

    override suspend fun generateText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): TextGenerationResult = withContext(Dispatchers.IO) {
        val requestBody = buildRequestBody(
            providerSetting = providerSetting,
            messages = messages,
            params = params,
            stream = false,
        )
        val nativeReplay = messages.any { it.nativeResponsesContext != null }
        val request = Request.Builder()
            .url("${providerSetting.baseUrl.trimEnd('/')}${providerSetting.responsesPath}")
            .tag(NativeResponsesCompactionRequest::class.java, NativeResponsesCompactionRequest.takeIf { nativeReplay })
            .headers(providerSetting.mergeCustomHeaders(params.customHeaders))
            .post(requestBody.toJsonRequestBody())
            .addHeader(
                "Authorization",
                "Bearer ${if (nativeReplay) providerSetting.apiKey.trim() else keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())}"
            )
            .addHeader("Content-Type", "application/json")
            .configureReferHeaders(providerSetting.baseUrl)
            .configureSessionHeaders(providerSetting.baseUrl, params.sessionId)
            .build()

        val cacheTrace = PromptCacheDiagnostics.begin(
            params.sessionId, providerSetting.id.toString(), request.url.toString(), requestBody,
            streaming = false, purpose = params.promptCacheDiagnosticPurpose,
            systemSections = params.promptCacheSystemSections?.inputs,
            firstTurn = params.promptCacheFirstTurn,
            layout = PromptCacheRequestLayout.RESPONSES,
        )

        // await() waits for the response headers; reading the body can still block.
        (if (nativeReplay) nativeClient else client).newCall(request).await().use { response ->
            if (!response.isSuccessful) {
                if (nativeReplay) throw nativeReplayHttpError(response)
                val detail = response.body.string()
                val message = "Failed to get response: ${response.code} $detail"
                throw (response.quotaException(message, detail) ?: Exception(message)).apply {
                    withHttpFailureMetadata(response, detail, enabled = params.captureQuotaRefusal)
                }
            }

            val bodyStr = response.body.string()
            Log.i(TAG, "generateText: response_chars=${bodyStr.length}")
            val bodyJson = if (nativeReplay) parseNativeResponse(bodyStr) else json.parseToJsonElement(bodyStr).jsonObject
            parseResponseOutput(bodyJson).also { cacheTrace?.reportUsage?.invoke(it.usage) }
        }
    }

    suspend fun compactResponses(
        provider: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): NativeResponsesCompactionResult = withContext(Dispatchers.IO) {
        val route = checkNotNull(provider.nativeResponsesCompactionRoute(params)) {
            "Native Compact requires the official OpenAI Responses API with one API key and no context overrides"
        }
        checkNativeReplay(provider, messages, params)
        val input = buildMessages(messages, params.model.inputModalities - Modality.VIDEO - Modality.AUDIO)
        check(input.isNotEmpty()) { "No history to compact" }
        val instructions = messages.filter { it.role == MessageRole.SYSTEM }
            .joinToString("\n") { it.toText() }.trim()
        val body = buildJsonObject {
            put("model", params.model.modelId)
            put("input", input)
            if (instructions.isNotEmpty()) put("instructions", instructions)
        }
        val request = Request.Builder()
            .url("${provider.baseUrl.trimEnd('/')}/responses/compact")
            .tag(NativeResponsesCompactionRequest::class.java, NativeResponsesCompactionRequest)
            .headers(provider.mergeCustomHeaders(params.customHeaders))
            .header("Authorization", "Bearer ${provider.apiKey.trim()}")
            .post(body.toJsonRequestBody())
            .configureReferHeaders(provider.baseUrl)
            .configureSessionHeaders(provider.baseUrl, params.sessionId)
            .build()
        val call = nativeClient.newCall(request)
        // await() stops waiting at the response headers. Bound the full HTTP exchange too.
        call.timeout().timeout(3, TimeUnit.MINUTES)
        call.await().use { response ->
            if (!response.isSuccessful) throw nativeReplayHttpError(response)
            // Keep saved payloads below Room's row read limit; a compact result can retain input items.
            if (response.body.source().request(MAX_COMPACT_RESPONSE_BYTES + 1)) {
                throw IOException("OpenAI Compact returned a context too large to store")
            }
            val result = parseNativeResponse(response.body.string())
            NativeResponsesCompactionResult(
                context = NativeResponsesContext(provider.id, params.model.modelId, route, parseNativeCompactionItems(result)),
                usage = parseTokenUsage(result["usage"]?.jsonObjectOrNull),
            )
        }
    }

    private fun checkNativeReplay(
        provider: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ) {
        for (message in messages) {
            val compacted = message.nativeResponsesContext ?: continue
            check(compacted.matches(provider, params)) {
                "Native Compact state requires its original OpenAI connection and model"
            }
        }
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): Flow<StreamChunk> = callbackFlow {
        val requestBody = buildRequestBody(
            providerSetting = providerSetting,
            messages = messages,
            params = params,
            stream = true,
        )
        val nativeReplay = messages.any { it.nativeResponsesContext != null }
        val request = Request.Builder()
            .url("${providerSetting.baseUrl.trimEnd('/')}${providerSetting.responsesPath}")
            .tag(NativeResponsesCompactionRequest::class.java, NativeResponsesCompactionRequest.takeIf { nativeReplay })
            .headers(providerSetting.mergeCustomHeaders(params.customHeaders))
            .post(requestBody.toJsonRequestBody())
            .addHeader(
                "Authorization",
                "Bearer ${if (nativeReplay) providerSetting.apiKey.trim() else keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())}"
            )
            .configureReferHeaders(providerSetting.baseUrl)
            .configureSessionHeaders(providerSetting.baseUrl, params.sessionId)
            .build()

        val cacheTrace = PromptCacheDiagnostics.begin(
            params.sessionId, providerSetting.id.toString(), request.url.toString(), requestBody,
            streaming = true, purpose = params.promptCacheDiagnosticPurpose,
            systemSections = params.promptCacheSystemSections?.inputs,
            firstTurn = params.promptCacheFirstTurn,
            layout = PromptCacheRequestLayout.RESPONSES,
        )
        val cacheUsage = cacheTrace?.let { AtomicReference<TokenUsage?>() }
        val completionReceived = AtomicBoolean(false)
        val canceledByCollector = AtomicBoolean(false)
        val receivedMeaningfulOutput = AtomicBoolean(false)

        val decoder = ResponseApiStreamDecoder()

        fun sendChunks(chunks: Iterable<StreamChunk>) {
            chunks.forEach { chunk ->
                if (chunk is StreamChunk.Usage) cacheUsage?.set(chunk.usage)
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
                if (data.trim() == "[DONE]") {
                    try {
                        sendChunks(decoder.accept(SseEvent(id = id, event = type, data = data)).chunks)
                    } catch (e: Throwable) {
                        Log.w(TAG, "onEvent: failed to finish decoder for [DONE]", e)
                    }
                    completionReceived.set(true)
                    close()
                    return
                }
                // A business error is already a complete response from the provider (context
                // length, moderation refusal, etc.) - classify it before handing the raw event
                // to the decoder so it surfaces as a non-retryable ResponseStreamErrorException
                // instead of a generic decode failure.
                val json = runCatching {
                    json.parseToJsonElement(data).jsonObject
                }.getOrElse { error ->
                    close(
                        ResponseStreamFailureException(
                            receivedMeaningfulOutput = receivedMeaningfulOutput.get(),
                            message = if (nativeReplay) "Invalid Responses stream JSON" else "Response stream contained invalid JSON: ${error.message.orEmpty()}",
                            cause = error.takeUnless { nativeReplay },
                        )
                    )
                    return
                }
                val eventType = json["type"]?.jsonPrimitive?.contentOrNull ?: type
                if (eventType == "error" || eventType == "response.failed") {
                    close(if (nativeReplay) nativeReplayError(json.responseErrorText("code")) else parseResponseStreamError(
                        json,
                        eventType,
                        captureQuotaRefusal = params.captureQuotaRefusal,
                        outputStarted = receivedMeaningfulOutput.get(),
                    ))
                    return
                }
                try {
                    val result = decoder.accept(SseEvent(id = id, event = type, data = data))
                    if (result.chunks.any { it !is StreamChunk.Usage && it !is StreamChunk.Finish }) {
                        receivedMeaningfulOutput.set(true)
                    }
                    sendChunks(result.chunks)
                    if (result.completed) {
                        completionReceived.set(true)
                        close()
                    }
                } catch (e: Throwable) {
                    close(
                        ResponseStreamFailureException(
                            receivedMeaningfulOutput = receivedMeaningfulOutput.get(),
                            message = "Failed to decode stream event: ${e.message.orEmpty()}",
                            cause = e,
                        )
                    )
                }
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (canceledByCollector.get() || completionReceived.get()) return
                if (response?.code == 413 && !receivedMeaningfulOutput.get()) {
                    close(RequestTooLargeException("Failed to get response: 413 Request too large"))
                    return
                }

                if (nativeReplay && response != null && !response.isSuccessful) {
                    close(nativeReplayHttpError(response))
                    return
                }
                var exception: Throwable = t ?: IOException(
                    "Response stream failed${response?.code?.let { " (HTTP $it)" }.orEmpty()}"
                )

                Log.w(TAG, "onFailure: type=${t?.javaClass?.simpleName} status=${response?.code}")

                val bodyRaw = if (nativeReplay) null else response?.body?.stringSafe()
                try {
                    if (!bodyRaw.isNullOrBlank()) {
                        val bodyElement = Json.parseToJsonElement(bodyRaw)
                        Log.d(TAG, "onFailure: parsed error response")
                        val detail = bodyElement.parseErrorDetail()
                        val code = (bodyElement as? JsonObject)?.responseErrorText("code")
                        exception = if (code != null && !detail.message.orEmpty().contains(code, ignoreCase = true)) {
                            IOException("$code: ${detail.message.orEmpty()}", detail)
                        } else {
                            detail
                        }
                        Log.i(TAG, "onFailure: provider error")
                    }
                } catch (_: Throwable) {
                    Log.w(TAG, "onFailure: malformed error body, chars=${bodyRaw.orEmpty().length}")
                }
                exception = response?.quotaException(exception.message.orEmpty(), bodyRaw) ?: exception
                if (receivedMeaningfulOutput.get()) {
                    exception = ResponseStreamFailureException(
                        receivedMeaningfulOutput = true,
                        message = "Response stream failed after partial output: ${exception.message.orEmpty()}",
                        cause = exception,
                    )
                }
                close(exception.withHttpFailureMetadata(
                    response, bodyRaw,
                    enabled = params.captureQuotaRefusal,
                    outputStarted = receivedMeaningfulOutput.get(),
                ))
            }

            override fun onClosed(eventSource: EventSource) {
                if (canceledByCollector.get() || completionReceived.get()) {
                    sendChunks(decoder.onClosed())
                    close()
                    return
                }
                close(
                    ResponseStreamFailureException(
                        receivedMeaningfulOutput = receivedMeaningfulOutput.get(),
                        message = if (receivedMeaningfulOutput.get()) {
                            "Response stream closed before completion after partial output"
                        } else {
                            "Response stream closed unexpectedly before response.completed or [DONE]"
                        },
                    )
                )
            }
        }

        val eventSource = EventSources.createFactory(if (nativeReplay) nativeClient else client)
            .newEventSource(request, listener)

        awaitClose {
            canceledByCollector.set(true)
            eventSource.cancel()
            cacheTrace?.reportUsage?.invoke(cacheUsage?.get())
        }
        // trySend 在缓冲满时会静默丢弃 delta，导致回复中间缺字 (#1295)，因此缓冲必须无界
    }.buffer(Channel.UNLIMITED).flowOn(Dispatchers.IO)

    fun createRequestBody(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
        stream: Boolean
    ): JsonObject = buildRequestBody(providerSetting, messages, params, stream)

    internal fun buildRequestBody(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
        stream: Boolean
    ): JsonObject {
        val host = providerSetting.baseUrl.toHttpUrl().host
        val capabilities = resolveResponseProviderCapabilities(host)
        checkNativeReplay(providerSetting, messages, params)
        // With a saved window the returned items are already the canonical prefix; current
        // system instructions belong at the request level, not before those items.
        val nativeCacheLayout = params.nativeResponsesCacheLayout && messages.none { it.nativeResponsesContext != null } &&
            supportsNativeResponsesCacheLayout(providerSetting, params.model.modelId, params.customBody)
        fun UIMessage.systemText() = parts.filterIsInstance<UIMessagePart.Text>()
            .filter { it.text.isNotEmpty() }.joinToString("\n") { it.text }
        val leading = messages.firstOrNull { it.role == MessageRole.SYSTEM && !it.isResponseTurnReference }?.systemText()
        val references = messages.filter { it.role == MessageRole.SYSTEM && it.isResponseTurnReference }
            .map { it.systemText() }.filter { it.isNotBlank() }
        return buildJsonObject {
            put("model", params.model.modelId)
            put("stream", stream)
            put("store", false)

            if (isModelAllowTemperature(params.model)) {
                if (params.temperature != null) put("temperature", params.temperature)
                if (params.topP != null) put("top_p", params.topP)
            }
            if (params.maxTokens != null) put("max_output_tokens", params.maxTokens)

            // On native GPT-6.2+ the stable developer item participates in the input prefix;
            // per-turn memory belongs in native top-level instructions, not replayed history.
            if (nativeCacheLayout) {
                if (references.isNotEmpty()) put("instructions", references.joinToString("\n"))
            } else if (leading != null || references.isNotEmpty()) {
                // If a route or custom-body change invalidated eligibility, never discard memory.
                put("instructions", (listOfNotNull(leading) + references).joinToString("\n"))
            }

            val inputModalities = if (supportsResponseAudioVideo(providerSetting.baseUrl, host, params.model.modelId)) {
                params.model.inputModalities
            } else params.model.inputModalities - Modality.VIDEO - Modality.AUDIO
            val input = buildMessages(messages, inputModalities, rawAudioBase64 = host == "openrouter.ai")
            if (nativeCacheLayout && !leading.isNullOrBlank()) {
                put("input", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "message")
                        put("role", "developer")
                        put("content", leading)
                    })
                    input.forEach { add(it) }
                })
            } else {
                put("input", input)
            }

            // reasoning
            if (params.model.abilities.contains(ModelAbility.REASONING)) {
                val level = params.reasoningLevel
                put("reasoning", buildJsonObject {
                    if (capabilities.supportsReasoningSummary) {
                        put("summary", "auto")
                    }
                    if (level != ReasoningLevel.AUTO) {
                        put("effort", level.effort)
                    }
                })
                if (capabilities.supportEncryptedContent) {
                    put("include", buildJsonArray {
                        add("reasoning.encrypted_content")
                    })
                }
            }

            // tools
            // Response API 的 tools 是扁平数组, 函数工具和内置工具可以共存, 必须写在同一个 key 下,
            // 否则后写入的会覆盖前者
            val useFunctionTools =
                params.model.abilities.contains(ModelAbility.TOOL) && params.tools.isNotEmpty()
            if (useFunctionTools || params.model.tools.isNotEmpty()) {
                putJsonArray("tools") {
                    if (useFunctionTools) {
                        params.tools.forEach { tool ->
                            add(buildJsonObject {
                                put("type", "function")
                                put("name", tool.name)
                                put("description", tool.description)
                                val schema = tool.parameters()
                                if (schema is InputSchema.Obj && schema.preserveOptionalFields) {
                                    put("strict", false)
                                }
                                put("parameters", json.encodeToJsonElement(schema))
                            })
                        }
                    }
                    // built-in tools
                    params.model.tools.forEach { builtInTool ->
                        when (builtInTool) {
                            BuiltInTools.Search -> {
                                add(buildJsonObject {
                                    put("type", "web_search")
                                })
                            }

                            BuiltInTools.UrlContext -> {} // not supported

                            BuiltInTools.ImageGeneration -> {
                                add(buildJsonObject {
                                    put("type", "image_generation")
                                    put("model", "gpt-image-2")
                                })
                            }
                        }
                    }
                }
            }
        }.mergeCustomBody(params.customBody)
    }

    fun buildMessages(
        messages: List<UIMessage>,
        supportInputModalities: List<Modality> = listOf(Modality.TEXT, Modality.IMAGE),
        rawAudioBase64: Boolean = false,
    ) = buildJsonArray {
        for (message in messages) {
            val compacted = message.nativeResponsesContext
            if (compacted != null) {
                compacted.items.forEach { add(it) }
                continue
            }
            if (message.role == MessageRole.SYSTEM || !message.isValidToUpload() && message.parts.none { part ->
                    part is UIMessagePart.Reasoning && part.metadataAs<OpenAIReasoningMetadata>()?.encryptedContent != null
                }
            ) continue
            if (message.role == MessageRole.ASSISTANT) {
                addAssistantItems(message, supportInputModalities)
            } else {
                addUserItems(message, supportInputModalities, rawAudioBase64)
            }
        }
    }

    private fun JsonArrayBuilder.addAssistantItems(message: UIMessage, supportInputModalities: List<Modality>) {
        val groups = groupPartsByToolBoundary(message.parts)
        val contentBuffer = mutableListOf<UIMessagePart>()

        for (group in groups) {
            when (group) {
                is PartGroup.Content -> {
                    val emittedReasoningIds = mutableSetOf<String>()
                    group.parts.forEach { part ->
                        when (part) {
                            is UIMessagePart.Reasoning -> {
                                val reasoningMetadata = part.metadataAs<OpenAIReasoningMetadata>()
                                val reasoningId = reasoningMetadata?.reasoningId
                                if (reasoningId != null && !emittedReasoningIds.add(reasoningId)) {
                                    return@forEach
                                }
                                // 先输出累积的文本/图片内容
                                if (contentBuffer.isNotEmpty()) {
                                    addContentItem(MessageRole.ASSISTANT, contentBuffer, supportInputModalities)
                                    contentBuffer.clear()
                                }
                                // 输出 reasoning item
                                val reasoningParts = if (reasoningId == null) {
                                    listOf(part)
                                } else {
                                    group.parts.filterIsInstance<UIMessagePart.Reasoning>().filter {
                                        it.metadataAs<OpenAIReasoningMetadata>()?.reasoningId == reasoningId
                                    }
                                }
                                add(buildJsonObject {
                                    put("type", "reasoning")
                                    reasoningId?.let { put("id", it) }
                                    put("summary", buildJsonArray {
                                        reasoningParts
                                            .filter { it.reasoningType == ReasoningType.SUMMARY_TEXT }
                                            .filter { it.reasoning.isNotEmpty() }
                                            .forEach {
                                                add(buildJsonObject {
                                                    put("type", "summary_text")
                                                    put("text", it.reasoning)
                                                })
                                            }
                                    })
                                    val encryptedContent = reasoningMetadata?.encryptedContent
                                    val content = reasoningParts
                                        .filter { it.reasoningType == ReasoningType.REASONING_TEXT }
                                        .filter { it.reasoning.isNotEmpty() }
                                    if (encryptedContent == null && content.isNotEmpty()) {
                                        put("content", buildJsonArray {
                                            content.forEach {
                                                add(buildJsonObject {
                                                    put("type", "reasoning_text")
                                                    put("text", it.reasoning)
                                                })
                                            }
                                        })
                                    }
                                    encryptedContent?.let {
                                        put("encrypted_content", it)
                                    }
                                })
                            }

                            is UIMessagePart.Image -> {
                                if (contentBuffer.isNotEmpty()) {
                                    addContentItem(MessageRole.ASSISTANT, contentBuffer, supportInputModalities)
                                    contentBuffer.clear()
                                }
                                addContentItem(MessageRole.USER, listOf(part), supportInputModalities)
                            }

                            is UIMessagePart.Text -> {
                                contentBuffer.add(part)
                            }

                            is UIMessagePart.ServerTool -> {
                                if (contentBuffer.isNotEmpty()) {
                                    addContentItem(MessageRole.ASSISTANT, contentBuffer, supportInputModalities)
                                    contentBuffer.clear()
                                }
                                addServerToolItem(part)
                            }

                            else -> {}
                        }
                    }
                }

                is PartGroup.Tools -> {
                    // 先输出累积的内容
                    if (contentBuffer.isNotEmpty()) {
                        addContentItem(MessageRole.ASSISTANT, contentBuffer, supportInputModalities)
                        contentBuffer.clear()
                    }

                    // 同一批并发工具调用需先输出全部 function_call，再输出对应结果。
                    group.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("type", "function_call")
                            put("call_id", tool.toolCallId)
                            put("name", tool.toolName)
                            // 归一化：残缺 JSON 与非对象入参一律退化为 {}，避免上游拒收整个会话。
                            // redactSecrets: password / private_key / token 等不得回灌给云端模型。
                            put("arguments", com.clma.ai.util.redactSecrets(tool.inputAsJsonObject()).toString())
                        })
                    }
                    group.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("type", "function_call_output")
                            put("call_id", tool.toolCallId)
                            val hasImage = tool.output.any { it is UIMessagePart.Image }
                            val supportsImageInput = Modality.IMAGE in supportInputModalities
                            if (hasImage && supportsImageInput) {
                                putJsonArray("output") {
                                    tool.output.forEach { part ->
                                        when (part) {
                                            is UIMessagePart.Image -> add(buildJsonObject {
                                                part.encodeBase64().onSuccess { encoded ->
                                                    put("type", "input_image")
                                                    put("image_url", encoded.base64)
                                                }.onFailure {
                                                    it.printStackTrace()
                                                    put("type", "input_text")
                                                    put("text", "Error: Failed to encode image to base64")
                                                }
                                            })
                                            is UIMessagePart.Text -> add(buildJsonObject {
                                                put("type", "input_text")
                                                put("text", part.text)
                                            })
                                            else -> {}
                                        }
                                    }
                                }
                            } else if (hasImage) {
                                // Text-only model: fold the image(s) into the placeholder
                                // text, mirroring ChatCompletionsAPI's toToolResultContent,
                                // so the model still sees that a tool produced an image
                                // without leaking image data it can't accept.
                                put(
                                    "output",
                                    tool.output.mapNotNull { part ->
                                        when (part) {
                                            is UIMessagePart.Text -> part.text
                                            is UIMessagePart.Image -> IMAGE_UNSUPPORTED_PLACEHOLDER
                                            else -> null
                                        }
                                    }.joinToString("\n")
                                )
                            } else {
                                put(
                                    "output",
                                    tool.output.filterIsInstance<UIMessagePart.Text>()
                                        .joinToString("\n") { it.text }
                                )
                            }
                        })
                        // No image lift here (issue #104): the Responses API allows
                        // input_image parts inline inside function_call_output.output
                        // above, which is in-spec, so a tool-returned image is already
                        // visible to the model without a follow-up user item that would
                        // otherwise separate one tool call's output from the next.
                    }
                }
            }
        }

        // 输出剩余内容
        if (contentBuffer.isNotEmpty()) {
            addContentItem(MessageRole.ASSISTANT, contentBuffer, supportInputModalities)
        }
    }

    private fun JsonArrayBuilder.addServerToolItem(tool: UIMessagePart.ServerTool) {
        val metadata = tool.metadataAs<ServerToolMetadata>()
        val protocol = metadata?.protocol
        if (protocol != null && protocol != ServerToolProtocol.OPENAI_RESPONSES) return

        val rawCall = metadata?.call.takeIf { protocol == ServerToolProtocol.OPENAI_RESPONSES }
        if (rawCall != null) {
            add(rawCall)
            return
        }

        add(buildJsonObject {
            put("type", "${tool.toolName.removeSuffix("_call")}_call")
            put("id", tool.toolCallId)
            put("status", tool.status.toOpenAIStatus())
            tool.input?.let { input ->
                if (tool.toolName.removeSuffix("_call") == "web_search") put("action", input)
                else if (input is JsonObject) input.forEach { (key, value) -> put(key, value) }
                else put("input", input)
            }
            tool.output?.let { put("output", it) }
        })
    }

    private fun JsonArrayBuilder.addUserItems(
        message: UIMessage,
        supportInputModalities: List<Modality>,
        rawAudioBase64: Boolean,
    ) {
        val contentParts = message.parts.filter {
            it is UIMessagePart.Text || it is UIMessagePart.Image ||
                it is UIMessagePart.Video && Modality.VIDEO in supportInputModalities ||
                it is UIMessagePart.Audio && Modality.AUDIO in supportInputModalities
        }
        if (contentParts.isNotEmpty()) {
            addContentItem(message.role, contentParts, supportInputModalities, rawAudioBase64)
        }
    }

    private fun JsonArrayBuilder.addContentItem(
        role: MessageRole,
        parts: List<UIMessagePart>,
        supportInputModalities: List<Modality>,
        rawAudioBase64: Boolean = false,
    ) {
        if (parts.isEmpty()) return

        add(buildJsonObject {
            put("role", JsonPrimitive(role.name.lowercase()))

            if (parts.isOnlyTextPart()) {
                put("content", (parts.first() as UIMessagePart.Text).text)
            } else {
                putJsonArray("content") {
                    parts.forEach { part ->
                        when (part) {
                            is UIMessagePart.Text -> {
                                add(buildJsonObject {
                                    put("type", if (role == MessageRole.USER) "input_text" else "output_text")
                                    put("text", part.text)
                                })
                            }

                            is UIMessagePart.Image -> {
                                add(buildJsonObject {
                                    if (Modality.IMAGE !in supportInputModalities) {
                                        put("type", "input_text")
                                        put("text", IMAGE_UNSUPPORTED_PLACEHOLDER)
                                    } else {
                                        part.encodeBase64().onSuccess { encodedImage ->
                                            put("type", "input_image")
                                            put("image_url", encodedImage.base64)
                                        }.onFailure {
                                            Log.w(TAG, "failed to encode image to base64", it)
                                            put("type", "input_text")
                                            put("text", "Error: Failed to encode image to base64")
                                        }
                                    }
                                })
                            }

                            is UIMessagePart.Audio -> if (Modality.AUDIO in supportInputModalities) {
                                add(OpenAIMultimodalParts.responseAudioContentPart(part.url, rawAudioBase64) {
                                    part.encodeBase64(false).getOrNull()
                                })
                            }

                            is UIMessagePart.Video -> if (Modality.VIDEO in supportInputModalities) {
                                add(OpenAIMultimodalParts.responseVideoContentPart(part.url) {
                                    part.encodeBase64(false).getOrNull()
                                })
                            }

                            else -> {}
                        }
                    }
                }
            }
        })
    }

    internal fun parseResponseOutput(jsonObject: JsonObject): TextGenerationResult {
        val outputs = jsonObject["output"]?.jsonArray ?: error("output not found")
        val parts = arrayListOf<UIMessagePart>()

        outputs.forEach { outputItem ->
            val output = outputItem.jsonObject
            val type = output["type"]?.jsonPrimitive?.content ?: error("output type not found")
            when (type) {
                "reasoning" -> {
                    val reasoningMetadata = OpenAIReasoningMetadata(
                        reasoningId = output["id"]?.jsonPrimitive?.contentOrNull,
                        encryptedContent = output["encrypted_content"]?.jsonPrimitive?.contentOrNull,
                    ).toMetadata()
                    val reasoningPartStart = parts.size
                    output["summary"]?.jsonArray.orEmpty().map { it.jsonObject }.forEach { part ->
                        val partType = part["type"]?.jsonPrimitive?.content ?: error("part type not found")
                        when (partType) {
                            "summary_text" -> {
                                val text = part["text"]?.jsonPrimitive?.content ?: error("text not found")
                                parts.add(
                                    UIMessagePart.Reasoning(
                                        reasoning = text,
                                        createdAt = Clock.System.now(),
                                        finishedAt = Clock.System.now(),
                                        metadata = reasoningMetadata,
                                        reasoningType = ReasoningType.SUMMARY_TEXT,
                                    )
                                )
                            }
                        }
                    }
                    output["content"]?.jsonArray.orEmpty().map { it.jsonObject }.forEach { part ->
                        if (part["type"]?.jsonPrimitive?.contentOrNull == "reasoning_text") {
                            parts.add(
                                UIMessagePart.Reasoning(
                                    reasoning = part["text"]?.jsonPrimitive?.content ?: error("text not found"),
                                    createdAt = Clock.System.now(),
                                    finishedAt = Clock.System.now(),
                                    metadata = reasoningMetadata,
                                    reasoningType = ReasoningType.REASONING_TEXT,
                                )
                            )
                        }
                    }
                    if (parts.size == reasoningPartStart) {
                        parts.add(
                            UIMessagePart.Reasoning(
                                reasoning = "",
                                createdAt = Clock.System.now(),
                                finishedAt = Clock.System.now(),
                                metadata = reasoningMetadata,
                                reasoningType = ReasoningType.REASONING_TEXT,
                            )
                        )
                    }
                }

                "function_call" -> {
                    val callId = output["call_id"]?.jsonPrimitive?.content ?: error("call_id not found")
                    val name = output["name"]?.jsonPrimitive?.content ?: error("name not found")
                    val arguments =
                        output["arguments"]?.jsonPrimitive?.content ?: error("arguments not found")
                    parts.add(
                        UIMessagePart.Tool(
                            toolCallId = callId,
                            toolName = name,
                            input = arguments,
                            output = emptyList()
                        )
                    )
                }

                "message" -> {
                    val content = output["content"]?.jsonArray ?: error("content not found")
                    content.map { it.jsonObject }.forEach { part ->
                        val partType = part["type"]?.jsonPrimitive?.content ?: error("part type not found")
                        when (partType) {
                            "output_text" -> {
                                val text = part["text"]?.jsonPrimitive?.content ?: error("text not found")
                                parts.add(
                                    UIMessagePart.Text(
                                        text = text
                                    )
                                )
                            }

                            else -> error("unknown part type $partType")
                        }
                    }
                }

                else -> if (isOpenAIServerToolCall(type)) {
                    parts.add(output.toOpenAIServerTool())
                }
            }
        }

        val status = jsonObject["status"]?.jsonPrimitive?.contentOrNull
        val incompleteReason = jsonObject["incomplete_details"]?.jsonObjectOrNull
            ?.get("reason")?.jsonPrimitive?.contentOrNull
        return TextGenerationResult(
            id = jsonObject["id"]?.jsonPrimitive?.contentOrNull ?: "",
            model = jsonObject["model"]?.jsonPrimitive?.contentOrNull ?: "",
            message = UIMessage(
                role = MessageRole.ASSISTANT,
                parts = parts,
            ),
            finishReason = if (status == "incomplete" && incompleteReason != null) "$status:$incompleteReason" else status,
            usage = parseTokenUsage(jsonObject["usage"]?.jsonObject)
        )
    }

    private fun parseTokenUsage(jsonObject: JsonObject?): TokenUsage? {
        if (jsonObject == null) return null
        // P2-11b: nullable hit count, so that a reported zero stays distinguishable.
        val cacheHitTokens = jsonObject["input_tokens_details"]?.jsonObjectOrNull?.get("cached_tokens")?.jsonPrimitive?.intOrNull
        return TokenUsage(
            promptTokens = jsonObject["input_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
            completionTokens = jsonObject["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
            totalTokens = jsonObject["total_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
            cachedTokens = cacheHitTokens ?: 0,
            cachedTokensReported = cacheHitTokens != null,
            reasoningTokens = jsonObject["output_tokens_details"]?.jsonObjectOrNull?.get("reasoning_tokens")?.jsonPrimitive?.intOrNull,
        )
    }
}

private const val MAX_COMPACT_RESPONSE_BYTES = 1024L * 1024

private fun parseNativeResponse(body: String): JsonObject =
    try {
        json.parseToJsonElement(body).jsonObject
    } catch (_: IllegalArgumentException) {
        // Serialization errors can include the original JSON, including the saved window.
        throw IOException("OpenAI returned invalid JSON for a native Compact request or replay")
    }

private fun nativeReplayHttpError(response: Response): IOException {
    if (response.code == 413) return RequestTooLargeException("OpenAI native Compact request was too large (HTTP 413)")
    val body = runCatching { response.peekBody(8_192).string() }.getOrNull()
    val code = body?.let { runCatching { parseNativeResponse(it).responseErrorText("code") }.getOrNull() }
    return nativeReplayError(code, response.code)
}

private fun nativeReplayError(code: String?, status: Int? = null): ResponseStreamErrorException {
    val safeCode = code?.takeIf { it in setOf("context_length_exceeded", "model_not_found", "unsupported_model", "invalid_encrypted_content") }
    val detail = listOfNotNull(status?.let { "HTTP $it" }, safeCode).joinToString(": ")
    return ResponseStreamErrorException(safeCode, "OpenAI native Compact request or replay failed" +
        if (detail.isEmpty()) "" else " ($detail)")
}

internal fun parseNativeCompactionItems(response: JsonObject): JsonArray {
    val output = response["output"] as? JsonArray
        ?: throw IOException("OpenAI Compact did not return a replacement context")
    if (output.any { it !is JsonObject } || output.none {
            val item = it as? JsonObject
            (item?.get("type") as? JsonPrimitive)?.content == "compaction" &&
                (item?.get("encrypted_content") as? JsonPrimitive)?.let { value ->
                    value.isString && value.content.isNotBlank()
                } == true
        }
    ) throw IOException("OpenAI Compact did not return valid encrypted state")
    return output
}

internal fun isOpenAIServerToolCall(type: String): Boolean =
    type.endsWith("_call") && type !in setOf(
        "function_call",
        "custom_tool_call",
        "computer_call",
        "local_shell_call",
        "shell_call",
        "image_generation_call",
    )

internal fun JsonObject.toOpenAIServerTool(): UIMessagePart.ServerTool {
    val type = get("type")?.jsonPrimitive?.contentOrNull ?: "server_tool_call"
    val protocolFields = setOf("type", "id", "status", "result", "output")
    val input = get("action") ?: JsonObject(filterKeys { it !in protocolFields })
        .takeUnless { it.isEmpty() }
    return UIMessagePart.ServerTool(
        toolCallId = get("id")?.jsonPrimitive?.contentOrNull ?: "",
        toolName = type.removeSuffix("_call"),
        input = input,
        output = get("output") ?: get("result"),
        status = get("status")?.jsonPrimitive?.contentOrNull.toServerToolStatus(),
        metadata = ServerToolMetadata(
            protocol = ServerToolProtocol.OPENAI_RESPONSES,
            call = this,
        ).toMetadata(),
    )
}

internal fun String?.toServerToolStatus(): ServerToolStatus = when (this) {
    "completed" -> ServerToolStatus.COMPLETED
    "failed", "incomplete", "cancelled" -> ServerToolStatus.FAILED
    else -> ServerToolStatus.IN_PROGRESS
}

private fun ServerToolStatus.toOpenAIStatus(): String = when (this) {
    ServerToolStatus.IN_PROGRESS -> "in_progress"
    ServerToolStatus.COMPLETED -> "completed"
    ServerToolStatus.FAILED -> "failed"
}

private fun isModelAllowTemperature(model: Model): Boolean {
    return !ModelRegistry.OPENAI_O_MODELS.match(model.modelId) && !ModelRegistry.GPT_5.match(model.modelId)
}

private fun List<UIMessagePart>.isOnlyTextPart(): Boolean {
    val gonnaSend = filter { it is UIMessagePart.Text || it is UIMessagePart.Image }.size
    val texts = filter { it is UIMessagePart.Text }.size
    return gonnaSend == texts && texts == 1
}

internal data class ResponseProviderCapabilities(
    val supportsReasoningSummary: Boolean = true,
    val supportEncryptedContent: Boolean = true
)

internal fun resolveResponseProviderCapabilities(host: String): ResponseProviderCapabilities {
    return when (host) {
        "ark.cn-beijing.volces.com" -> ResponseProviderCapabilities(
            supportsReasoningSummary = false,
            supportEncryptedContent = false
        )

        else -> ResponseProviderCapabilities()
    }
}
