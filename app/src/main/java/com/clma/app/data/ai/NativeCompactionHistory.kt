package com.clma.app.data.ai

import com.clma.ai.core.MessageRole
import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.ui.ServerToolMetadata
import com.clma.ai.ui.ServerToolProtocol
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.metadataAs

@Suppress("DEPRECATION")
internal fun prepareNativeCompactionHistory(
    source: List<UIMessage>,
    model: Model,
    additionalPrompt: String,
): List<UIMessage> {
    fun canReplay(message: UIMessage, part: UIMessagePart): Boolean = when (part) {
        is UIMessagePart.Text -> true
        is UIMessagePart.Reasoning -> message.role == MessageRole.ASSISTANT
        is UIMessagePart.ServerTool -> message.role == MessageRole.ASSISTANT &&
            part.metadataAs<ServerToolMetadata>()?.protocol.let { it == null || it == ServerToolProtocol.OPENAI_RESPONSES }
        is UIMessagePart.Image -> Modality.IMAGE in model.inputModalities
        is UIMessagePart.Tool -> message.role == MessageRole.ASSISTANT && part.isExecuted && part.output.all {
            it is UIMessagePart.Text || it is UIMessagePart.Image && Modality.IMAGE in model.inputModalities
        }
        else -> false
    }
    val history = source.filter { it.role != MessageRole.SYSTEM }.map { message ->
        // Automatic compaction uses projected messages; a document may already be inlined as
        // text. Manual compaction must not silently omit an attachment that was never projected.
        val parts = if (message.parts.any { it is UIMessagePart.Text && ContextBudgetPlanner.isInlinedDocumentText(it.text) }) {
            message.parts.filterNot { it is UIMessagePart.Document }
        } else message.parts
        check((message.role == MessageRole.USER || message.role == MessageRole.ASSISTANT || parts.isEmpty()) &&
            parts.all { canReplay(message, it) }
        ) {
            "Some selected messages or attachments cannot be replayed by OpenAI Compact. Choose another engine."
        }
        if (parts === message.parts) message else message.copy(parts = parts)
    }
    return if (additionalPrompt.isBlank()) history else listOf(UIMessage.system(additionalPrompt)) + history
}
