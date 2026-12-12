package com.clma.ai.provider.providers.google

import com.clma.ai.core.InputSchema
import com.clma.ai.core.MessageRole
import com.clma.ai.core.TokenUsage
import com.clma.ai.provider.Modality
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.provider.googleThinkingLevelName
import com.clma.ai.ui.ReasoningType
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.util.RequestTooLargeException
import com.clma.ai.util.json
import com.clma.ai.util.mergeCustomBody
import com.clma.ai.util.quotaException
import com.clma.ai.util.sanitizeForGeminiSchema
import com.clma.ai.util.withHttpFailureMetadata
import com.clma.common.http.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import kotlin.uuid.Uuid

private const val THOUGHT = "gemini_interactions_thought"

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
private fun JsonObject.int(key: String) = (get(key) as? JsonPrimitive)?.intOrNull
private fun JsonObject.obj(key: String) = get(key) as? JsonObject
private fun JsonObject.array(key: String) = get(key) as? JsonArray
private fun JsonObject.kind() = string("type")
private fun textBlock(text: String) = buildJsonObject {
    put("type", "text")
    put("text", text)
}

private fun textStep(type: String, texts: List<String>) = buildJsonObject {
    put("type", type)
    put("content", JsonArray(texts.map(::textBlock)))
}

/**
 * Uses the stateless steps-based Interactions API (2026-05-20 revision). CLmA owns the
 * transcript; never hand the provider a previous_interaction_id or enable server storage.
 * https://ai.google.dev/gemini-api/docs/get-started
 */
internal fun buildInteractionsBody(
    messages: List<UIMessage>,
    params: TextGenerationParams,
    stream: Boolean,
): JsonObject {
    require(params.model.tools.isEmpty()) { "Gemini Interactions does not yet support Google server tools" }
    require(params.model.outputModalities.all { it == Modality.TEXT }) {
        "Gemini Interactions currently supports text output only"
    }
    require(params.customBody.none {
        it.key in setOf("store", "previous_interaction_id", "background", "stream", "model", "input", "tools", "agent")
    }) { "Custom request body cannot override Gemini Interactions protocol or storage fields" }

    val system = mutableListOf<String>()
    val steps = mutableListOf<JsonObject>()
    messages.forEach { message ->
        if (message.role == MessageRole.USER || message.role == MessageRole.SYSTEM) {
            val text = message.parts.map {
                check(it is UIMessagePart.Text) { "Gemini Interactions currently supports text chats without attachments" }
                it.text
            }.filter(String::isNotBlank)
            if (text.isNotEmpty()) {
                if (message.role == MessageRole.SYSTEM) system += text
                else steps += textStep("user_input", text)
            }
            return@forEach
        }

        val results = mutableListOf<JsonObject>()
        fun flushResults() {
            steps += results
            results.clear()
        }

        message.parts.forEach { part ->
            if (part !is UIMessagePart.Tool && results.isNotEmpty()) flushResults()
            when (part) {
                is UIMessagePart.Text -> if (part.text.isNotBlank()) when (message.role) {
                    MessageRole.ASSISTANT -> steps += textStep("model_output", listOf(part.text))
                    else -> error("Gemini Interactions requires structured assistant tool results")
                }

                is UIMessagePart.Reasoning -> if (message.role == MessageRole.ASSISTANT) {
                    // Do not invent or replay signatures from other protocols.
                    part.metadata?.obj(THOUGHT)?.takeIf { it.kind() == "thought" }?.let(steps::add)
                }

                is UIMessagePart.Tool -> {
                    require(message.role == MessageRole.ASSISTANT && part.isExecuted) {
                        "Gemini Interactions cannot replay an unfinished tool call"
                    }
                    steps += buildJsonObject {
                        put("type", "function_call")
                        put("id", part.toolCallId)
                        put("name", part.toolName)
                        put("arguments", part.inputAsJsonObject())
                    }
                    results += buildJsonObject {
                        put("type", "function_result")
                        put("call_id", part.toolCallId)
                        put("name", part.toolName)
                        put("result", buildJsonArray {
                            part.output.forEach {
                                require(it is UIMessagePart.Text) { "Gemini Interactions supports text tool results only" }
                                add(textBlock(it.text))
                            }
                        })
                    }
                }

                else -> error("Gemini Interactions currently supports text chats without attachments")
            }
        }
        flushResults()
    }
    require(steps.isNotEmpty()) { "Gemini Interactions requires a chat message" }

    return buildJsonObject {
        put("model", params.model.modelId.removePrefix("models/"))
        put("store", false)
        put("stream", stream)
        put("input", JsonArray(steps))
        if (system.isNotEmpty()) put("system_instruction", system.joinToString("\n\n"))
        val generationConfig = buildJsonObject {
            params.temperature?.let { put("temperature", it) }
            params.topP?.let { put("top_p", it) }
            params.maxTokens?.let { put("max_output_tokens", it) }
            googleThinkingLevelName(params.model.modelId, params.reasoningLevel)
                ?.let {
                    put("thinking_level", it.lowercase())
                    put("thinking_summaries", "auto")
                }
        }
        if (generationConfig.isNotEmpty()) put("generation_config", generationConfig)
        if (ModelAbility.TOOL in params.model.abilities && params.tools.isNotEmpty()) put("tools", JsonArray(params.tools.map { tool ->
            buildJsonObject {
                put("type", "function")
                put("name", tool.name)
                put("description", tool.description)
                tool.parameters()?.let {
                    put("parameters", json.encodeToJsonElement(InputSchema.serializer(), it)
                        .sanitizeForGeminiSchema())
                }
            }
        }))
    }.mergeCustomBody(params.customBody)
}

private fun JsonObject.usage(): TokenUsage? = obj("usage")?.let {
    val thought = it.int("total_thought_tokens")
    TokenUsage(
        promptTokens = it.int("total_input_tokens") ?: 0,
        completionTokens = (it.int("total_output_tokens") ?: 0) + (thought ?: 0),
        cachedTokens = it.int("total_cached_tokens") ?: 0,
        totalTokens = it.int("total_tokens") ?: 0,
        cachedTokensReported = it.int("total_cached_tokens") != null,
        reasoningTokens = thought,
    )
}

private fun JsonObject.finishReason(): String = when (string("status")) {
    "completed" -> "stop"
    "requires_action" -> "tool_calls"
    else -> error("Gemini Interactions did not successfully complete")
}

internal fun parseInteractionsResult(interaction: JsonObject, params: TextGenerationParams): TextGenerationResult {
    val finish = interaction.finishReason()
    val parts = interaction.array("steps").orEmpty().flatMap { entry ->
        val step = entry as? JsonObject ?: error("Invalid Gemini Interactions step")
        when (step.kind()) {
            "model_output" -> step.array("content").orEmpty().map {
                val content = it as? JsonObject ?: error("Invalid Gemini Interactions content")
                check(content.kind() == "text") { "Unsupported Gemini Interactions output" }
                UIMessagePart.Text(requireNotNull(content.string("text")))
            }
            "thought" -> listOf(UIMessagePart.Reasoning(
                reasoning = step.array("summary").orEmpty().mapNotNull { (it as? JsonObject)?.string("text") }.joinToString(""),
                metadata = buildJsonObject { put(THOUGHT, step) },
                reasoningType = ReasoningType.SUMMARY_TEXT,
            ))
            "function_call" -> listOf(UIMessagePart.Tool(
                toolCallId = requireNotNull(step.string("id")).also { require(it.isNotBlank()) },
                toolName = requireNotNull(step.string("name")).also { require(it.isNotBlank()) },
                input = requireNotNull(step.obj("arguments")).toString(),
            ))
            else -> error("Unsupported Gemini Interactions step")
        }
    }
    check(parts.any { it is UIMessagePart.Text || it is UIMessagePart.Tool }) { "Empty Gemini Interactions output" }
    val callIds = parts.filterIsInstance<UIMessagePart.Tool>().map { it.toolCallId }
    check((finish == "tool_calls") == callIds.isNotEmpty() && callIds.distinct().size == callIds.size) {
        "Invalid Gemini Interactions tool calls"
    }
    return TextGenerationResult(
        id = interaction.string("id")?.takeIf(String::isNotBlank) ?: Uuid.random().toString(),
        model = params.model.modelId,
        message = UIMessage(role = MessageRole.ASSISTANT, parts = parts),
        finishReason = finish,
        usage = interaction.usage(),
    )
}

internal class InteractionsDecoder {
    private data class Step(
        val initial: JsonObject,
        val arguments: StringBuilder = StringBuilder(),
        val summary: StringBuilder = StringBuilder(),
        var signature: String? = null,
    )

    private val steps = linkedMapOf<Int, Step>()
    private var sawOutput = false
    private val calls = linkedMapOf<String, Pair<String, JsonObject>>()

    fun accept(event: String?, data: JsonObject): List<StreamChunk> = buildList {
        val kind = data.string("event_type") ?: event
        fun index() = requireNotNull(data.int("index")).also { require(it >= 0) }
        when (kind) {
            "interaction.created", "interaction.in_progress" -> Unit
            "step.start" -> {
                val index = index()
                val initial = requireNotNull(data.obj("step"))
                check(index !in steps) { "Duplicate Gemini Interactions step" }
                val step = Step(initial)
                steps[index] = step
                when (initial.kind()) {
                    "model_output" -> add(StreamChunk.TextStart("interactions-$index"))
                    "thought" -> {
                        add(StreamChunk.ReasoningStart("interactions-$index", reasoningType = ReasoningType.SUMMARY_TEXT))
                        initial.array("summary").orEmpty().mapNotNull { (it as? JsonObject)?.string("text") }
                            .forEach {
                                step.summary.append(it)
                                add(StreamChunk.ReasoningDelta("interactions-$index", it, reasoningType = ReasoningType.SUMMARY_TEXT))
                            }
                    }
                    "function_call" -> Unit // Emit only after the complete argument object is validated.
                    else -> error("Unsupported Gemini Interactions stream step")
                }
            }
            "step.delta" -> {
                val index = index()
                val step = checkNotNull(steps[index]) { "Gemini Interactions delta has no step" }
                val delta = requireNotNull(data.obj("delta"))
                when (step.initial.kind() to delta.kind()) {
                    "model_output" to "text" -> {
                        val text = requireNotNull(delta.string("text"))
                        if (text.isNotEmpty()) {
                            sawOutput = true
                            add(StreamChunk.TextDelta("interactions-$index", text))
                        }
                    }
                    "thought" to "thought_summary" -> {
                        val text = requireNotNull(delta.obj("content")?.string("text"))
                        step.summary.append(text)
                        add(StreamChunk.ReasoningDelta("interactions-$index", text, reasoningType = ReasoningType.SUMMARY_TEXT))
                    }
                    "thought" to "thought_signature" -> step.signature = requireNotNull(delta.string("signature"))
                    "function_call" to "arguments_delta" -> step.arguments.append(requireNotNull(delta.string("arguments")))
                    else -> error("Unsupported Gemini Interactions stream delta")
                }
            }
            "step.stop" -> {
                val index = index()
                val step = checkNotNull(steps.remove(index)) { "Gemini Interactions ended an unknown step" }
                when (step.initial.kind()) {
                    "model_output" -> add(StreamChunk.TextEnd("interactions-$index"))
                    "thought" -> {
                        val metadata = buildJsonObject {
                            put(THOUGHT, buildJsonObject {
                                put("type", "thought")
                                (step.signature ?: step.initial.string("signature"))?.takeIf(String::isNotBlank)
                                    ?.let { put("signature", it) }
                                if (step.summary.isNotEmpty()) put("summary", JsonArray(listOf(textBlock(step.summary.toString()))))
                            })
                        }
                        add(StreamChunk.ReasoningEnd("interactions-$index", metadata))
                    }
                    "function_call" -> {
                        val id = requireNotNull(step.initial.string("id")).also { require(it.isNotBlank()) }
                        val name = requireNotNull(step.initial.string("name")).also { require(it.isNotBlank()) }
                        val args = if (step.arguments.isNotEmpty()) {
                            json.parseToJsonElement(step.arguments.toString()) as? JsonObject
                        } else step.initial.obj("arguments")
                        checkNotNull(args) { "Invalid Gemini Interactions function arguments" }
                        check(id !in calls) { "Duplicate Gemini Interactions function call" }
                        calls[id] = name to args
                    }
                    else -> error("Unsupported Gemini Interactions stream step")
                }
            }
            "interaction.completed" -> {
                val interaction = requireNotNull(data.obj("interaction"))
                val finish = interaction.finishReason()
                check(steps.isEmpty() && (sawOutput || calls.isNotEmpty()) &&
                    ((finish == "tool_calls") == calls.isNotEmpty())) {
                    "Incomplete Gemini Interactions stream"
                }
                calls.forEach { (id, call) ->
                    add(StreamChunk.ToolCallStart(id, call.first))
                    add(StreamChunk.ToolCallDelta(id, inputDelta = call.second.toString()))
                    add(StreamChunk.ToolCallEnd(id))
                }
                interaction.usage()?.let { add(StreamChunk.Usage(it)) }
                add(StreamChunk.Finish(finish, interaction.string("id"), interaction.string("model")))
            }
            "interaction.failed", "interaction.cancelled", "error" -> error("Gemini Interactions stream failed")
            else -> error("Unknown Gemini Interactions stream event")
        }
    }
}

internal class GeminiInteractionsTransport(private val client: OkHttpClient) {
    suspend fun generate(request: Request, params: TextGenerationParams): TextGenerationResult =
        client.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw failure(response, params)
            val body = json.parseToJsonElement(response.body.string()) as? JsonObject
                ?: error("Invalid Gemini Interactions response")
            parseInteractionsResult(body, params)
        }

    fun stream(
        params: TextGenerationParams,
        request: suspend () -> Request,
    ): Flow<StreamChunk> = callbackFlow {
        val decoder = InteractionsDecoder()
        val streamRequest = request().newBuilder().header("Accept", "text/event-stream").build()
        val source = EventSources.createFactory(client).newEventSource(streamRequest, object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                try {
                    val body = json.parseToJsonElement(data) as? JsonObject ?: error("Invalid Gemini Interactions event")
                    val chunks = decoder.accept(type, body)
                    for (chunk in chunks) {
                        if (trySendBlocking(chunk).isFailure) return
                    }
                    if (chunks.any { it is StreamChunk.Finish }) close()
                } catch (e: Exception) {
                    close(e)
                }
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                close(if (response != null && !response.isSuccessful) failure(response, params)
                    else t ?: IllegalStateException("Gemini Interactions connection failed"))
            }

            override fun onClosed(eventSource: EventSource) {
                close(IllegalStateException("Gemini Interactions stream ended before completion"))
            }
        })
        awaitClose { source.cancel() }
    }.flowOn(Dispatchers.IO)

    private fun failure(response: Response, params: TextGenerationParams): Throwable {
        if (response.code == 413) return RequestTooLargeException("Gemini Interactions request is too large")
        val detail = runCatching { response.body.string() }.getOrNull()
        val message = "Gemini Interactions HTTP ${response.code}"
        val error = response.quotaException(message, detail) ?: IllegalStateException(message)
        return error.withHttpFailureMetadata(response, detail, enabled = params.captureQuotaRefusal) ?: error
    }
}
