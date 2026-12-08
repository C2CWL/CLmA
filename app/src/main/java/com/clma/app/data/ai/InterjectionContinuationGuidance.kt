package com.clma.app.data.ai

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import kotlin.uuid.Uuid

private const val INTERJECTION_CONTINUATION_GUIDANCE =
    "<system-reminder>Address the user's interjection normally if it has not been answered. " +
        "In later tool rounds, if you have already answered it, do not repeat the same answer " +
        "before each tool call or in the final reply. Continue the task as appropriate and " +
        "report new findings, changes, or blockers normally. Follow existing tool permissions " +
        "and approval requirements.</system-reminder>"

/**
 * Decorate only a request-local copy of the last real message in each drained batch.
 * Keeping the conditional wording at the same point from the first request protects
 * the cached history prefix as tool rounds are appended. No extra role/message is
 * introduced, and the saved conversation and tool calls/results are not rewritten.
 */
internal fun List<UIMessage>.withInterjectionContinuationGuidance(
    anchors: Set<Uuid>,
): List<UIMessage> {
    if (anchors.isEmpty()) return this
    return map { message ->
        if (message.id in anchors && message.role == MessageRole.USER && !message.isSynthetic) {
            // Keep existing text-only provider payloads as text (rather than changing a
            // single-part Chat Completions string into a multipart content array).
            val lastText = message.parts.indexOfLast { it is UIMessagePart.Text }
            val parts = if (lastText < 0) {
                message.parts + UIMessagePart.Text(INTERJECTION_CONTINUATION_GUIDANCE)
            } else {
                message.parts.mapIndexed { index, part ->
                    if (index == lastText && part is UIMessagePart.Text) {
                        part.copy(text = part.text + "\n\n" + INTERJECTION_CONTINUATION_GUIDANCE)
                    } else {
                        part
                    }
                }
            }
            message.copy(parts = parts)
        } else {
            message
        }
    }
}
