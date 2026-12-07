package com.clma.app.data.ai.transformers

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import kotlin.time.Clock
import kotlin.time.Instant

private val THINKING_REGEX = Regex("\\A\\s*<think>([\\s\\S]*?)(</think>|$)")
private val CLOSED_THINKING_REGEX = Regex("\\A\\s*<think>([\\s\\S]*?)</think>")

// 部分供应商不会返回reasoning parts, 或者同时返回reasoning字段与正文<think>标签, 所以需要这个transformer
object ThinkTagTransformer : OutputMessageTransformer {
    override suspend fun visualTransform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        return messages.transformThinkTags(
            now = Clock.System.now(),
            generationFinished = false,
        )
    }

    override suspend fun onGenerationFinish(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        return messages.transformThinkTags(
            now = Clock.System.now(),
            generationFinished = true,
        )
    }
}

internal fun List<UIMessage>.transformThinkTags(
    now: Instant,
    generationFinished: Boolean,
): List<UIMessage> = map { message ->
    if (message.role != MessageRole.ASSISTANT) {
        return@map message
    }
    // A new tool round can append to the same assistant message. Its first
    // text part is not necessarily the first text part of the whole message.
    val parts = buildList {
        var start = 0
        message.parts.forEachIndexed { index, part ->
            if (part is UIMessagePart.Tool || part is UIMessagePart.ServerTool ||
                part is UIMessagePart.ToolResult
            ) {
                addAll(transformThinkSegment(message, message.parts.subList(start, index), now, generationFinished))
                add(part)
                start = index + 1
            }
        }
        addAll(transformThinkSegment(message, message.parts.subList(start, message.parts.size), now, generationFinished))
    }
    if (parts == message.parts) message else message.copy(parts = parts)
}

private fun transformThinkSegment(
    message: UIMessage,
    segment: List<UIMessagePart>,
    now: Instant,
    generationFinished: Boolean,
): List<UIMessagePart> {
    val reasoningIndex = segment.indexOfFirst { it is UIMessagePart.Reasoning }
    val native = segment.getOrNull(reasoningIndex) as? UIMessagePart.Reasoning
    val textIndex = segment.indexOfFirst { it is UIMessagePart.Text && it.text.isNotBlank() }
    val text = segment.getOrNull(textIndex) as? UIMessagePart.Text
    // Preserve arbitrary answer prose. During streaming a leading explicit <think>
    // can be missing its closing delimiter even when native reasoning is also present.
    val regex = if (native != null && native.reasoning.isNotBlank() && generationFinished) {
        CLOSED_THINKING_REGEX
    } else THINKING_REGEX
    val match = text?.let { regex.find(it.text) }

    fun finish(part: UIMessagePart): UIMessagePart =
        if (generationFinished && part is UIMessagePart.Reasoning && part.finishedAt == null) {
            part.copy(finishedAt = now)
        } else part

    if (match == null || text == null) return if (generationFinished) segment.map(::finish) else segment

    val extracted = match.groupValues[1].trim()
    val closed = regex === CLOSED_THINKING_REGEX || match.groups[2]?.value == "</think>"
    val finishTime = if (generationFinished || closed) now else null
    val reasoning = if (native != null) {
        val combined = when {
            native.reasoning.isBlank() -> extracted
            extracted.isBlank() || native.reasoning.trim() == extracted -> native.reasoning
            else -> native.reasoning.trimEnd() + "\n\n" + extracted
        }
        native.copy(reasoning = combined, finishedAt = native.finishedAt ?: finishTime)
    } else UIMessagePart.Reasoning(
        reasoning = extracted,
        createdAt = message.createdAt.toInstant(timeZone = TimeZone.currentSystemDefault()),
        finishedAt = finishTime,
    )
    val answer = text.copy(text = text.text.removeRange(match.range))
    return buildList {
        segment.forEachIndexed { index, part ->
            when (index) {
                reasoningIndex -> add(reasoning)
                textIndex -> {
                    if (reasoningIndex < 0) add(reasoning)
                    add(answer)
                }
                else -> add(finish(part))
            }
        }
    }
}
