package com.clma.app.data.chatgptplan

import com.clma.ai.core.MessageRole
import com.clma.ai.core.TokenUsage
import com.clma.ai.provider.ImageGenerationParams
import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.Provider
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.ui.ImageGenerationItem
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.common.http.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

internal class ChatGptPlanProvider(
    private val client: OkHttpClient,
    private val session: ChatGptPlanSession,
) : Provider<ProviderSetting.Codex> {
    override suspend fun listModels(providerSetting: ProviderSetting.Codex): List<Model> = withContext(Dispatchers.IO) {
        val response = session.withAccess { access ->
            client.newCall(
                Request.Builder().url("$PLAN_RESOURCE/models").header("Authorization", "Bearer $access").build(),
            ).await()
        }
        response.use {
            if (!it.isSuccessful) throw problemFor(it.code)
            planModels(parsePlanJson(it))
        }
    }

    override suspend fun generateText(
        providerSetting: ProviderSetting.Codex,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult {
        var finish: StreamChunk.Finish? = null
        var usage: TokenUsage? = null
        val output = StringBuilder()
        streamText(providerSetting, messages, params).collect { chunk ->
            when (chunk) {
                is StreamChunk.TextDelta -> output.append(chunk.text)
                is StreamChunk.Finish -> finish = chunk
                is StreamChunk.Usage -> usage = chunk.usage
                else -> Unit
            }
        }
        return TextGenerationResult(
            id = finish?.responseId.orEmpty(),
            model = finish?.model ?: params.model.modelId,
            message = UIMessage.assistant(output.toString()),
            finishReason = finish?.finishReason,
            usage = usage,
        )
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.Codex,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = callbackFlow {
        val body = planRequest(messages, params.model.modelId)
            .toString().toRequestBody("application/json".toMediaType())
        val decoder = PlanSse()
        val source = session.withAccess { access ->
            val request = Request.Builder().url("$PLAN_RESOURCE/responses")
                .header("Authorization", "Bearer $access")
                .header("Accept", "text/event-stream")
                .post(body)
                .build()
            EventSources.createFactory(client).newEventSource(request, object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    try {
                        decoder.event(data).forEach {
                            if (trySendBlocking(it).isFailure) {
                                eventSource.cancel()
                                return
                            }
                        }
                        if (decoder.completed) {
                            close()
                            eventSource.cancel()
                        }
                    } catch (e: PlanFailure) {
                        close(e)
                        eventSource.cancel()
                    } catch (_: Exception) {
                        close(PlanFailure(PlanProblem.INVALID))
                        eventSource.cancel()
                    }
                }

                override fun onClosed(eventSource: EventSource) {
                    if (!decoder.completed) close(PlanFailure(PlanProblem.NETWORK))
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    if (!decoder.completed) close(problemFor(response?.code))
                }
            })
        }
        awaitClose { source.cancel() }
    }

    override suspend fun generateImage(
        providerSetting: ProviderSetting,
        params: ImageGenerationParams,
    ): Flow<ImageGenerationItem> = error("ChatGPT plan preview supports text only.")
}

internal fun planModels(catalog: JsonObject): List<Model> {
    val items = catalog["models"] as? JsonArray ?: throw PlanFailure(PlanProblem.INVALID)
    return items.mapNotNull { item ->
        val model = item as? JsonObject ?: return@mapNotNull null
        if (model.string("visibility") != "list") return@mapNotNull null
        val slug = model.string("slug")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        Model(
            modelId = slug,
            displayName = model.string("display_name")?.takeIf { it.isNotBlank() } ?: slug,
            inputModalities = listOf(Modality.TEXT),
            outputModalities = listOf(Modality.TEXT),
        )
    }.distinctBy { it.modelId }
}

internal fun planRequest(messages: List<UIMessage>, model: String): JsonObject = buildJsonObject {
    put("model", model)
    put("store", false)
    put("stream", true)
    put("input", buildJsonArray {
        messages.forEach { message ->
            // This preview is intentionally text-only. Do not silently discard attachments
            // from the current turn, or load their contents while constructing the request.
            require(message.parts.none {
                it is UIMessagePart.Image || it is UIMessagePart.Video ||
                    it is UIMessagePart.Audio || it is UIMessagePart.Document
            }) { "ChatGPT plan preview supports text only. Use another provider to send attachments." }
            if (message.role == MessageRole.TOOL) return@forEach
            val text = message.parts.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
            if (text.isBlank()) return@forEach
            add(buildJsonObject {
                put("role", when (message.role) {
                    MessageRole.SYSTEM -> if (message.isResponseTurnReference) "user" else "developer"
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "assistant"
                    MessageRole.TOOL -> error("Unexpected tool message")
                })
                put("content", text)
            })
        }
    })
}

internal fun problemFor(code: Int?): PlanFailure = PlanFailure(
    when (code) {
        401 -> PlanProblem.RECONNECT
        403 -> PlanProblem.NOT_GRANTED
        429 -> PlanProblem.RATE_LIMITED
        null, in 500..599 -> PlanProblem.NETWORK
        else -> PlanProblem.INVALID
    },
)

internal class PlanSse {
    private val openParts = linkedSetOf<String>()
    var completed = false
        private set

    fun event(data: String): List<StreamChunk> {
        if (completed || data == "[DONE]") return emptyList()
        val event = Json.parseToJsonElement(data).jsonObject
        val id = event.string("item_id").orEmpty() + ":" + (event["content_index"] as? JsonPrimitive)?.intOrNull.orZero()
        return when (event.string("type")) {
            "response.output_text.delta", "response.refusal.delta" -> buildList {
                val text = event.string("delta") ?: return@buildList
                if (openParts.add(id)) add(StreamChunk.TextStart(id))
                add(StreamChunk.TextDelta(id, text))
            }
            "response.output_text.done", "response.refusal.done" ->
                if (openParts.remove(id)) listOf(StreamChunk.TextEnd(id)) else emptyList()
            "response.completed" -> {
                val response = event.obj("response") ?: throw PlanFailure(PlanProblem.INVALID)
                completed = true
                buildList {
                    openParts.forEach { add(StreamChunk.TextEnd(it)) }
                    openParts.clear()
                    response.obj("usage")?.let { usage ->
                        val cached = usage.obj("input_tokens_details")?.integer("cached_tokens")
                        add(StreamChunk.Usage(TokenUsage(
                            promptTokens = usage.integer("input_tokens").orZero(),
                            completionTokens = usage.integer("output_tokens").orZero(),
                            cachedTokens = cached.orZero(),
                            totalTokens = usage.integer("total_tokens").orZero(),
                            cachedTokensReported = cached != null,
                            reasoningTokens = usage.obj("output_tokens_details")?.integer("reasoning_tokens"),
                        )))
                    }
                    add(StreamChunk.Finish("stop", response.string("id"), response.string("model")))
                }
            }
            "response.failed", "response.incomplete", "error" -> {
                val providerCode = event.string("code") ?: event.obj("response")?.obj("error")?.string("code")
                throw if (providerCode in setOf("rate_limit_exceeded", "usage_limit_reached", "insufficient_quota")) {
                    PlanFailure(PlanProblem.RATE_LIMITED)
                } else PlanFailure(PlanProblem.INVALID)
            }
            else -> emptyList()
        }
    }

    private fun JsonObject.integer(key: String): Int? = (get(key) as? JsonPrimitive)?.intOrNull
    private fun Int?.orZero() = this ?: 0
}
