package com.clma.app.data.ai

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.CompactionEngine
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.ConversationCompaction
import kotlin.uuid.Uuid

/**
 * Presentation-only representation of an automatic context compaction.
 *
 * The summary remains in [ConversationCompaction] as the request-context replacement. This
 * synthetic tool is attached to the assistant message that triggered compaction only so the
 * chat UI can explain what happened. It is always stripped before a request or a later
 * compaction source is built.
 */
internal object ContextCompactionPresentation {
    const val TOOL_NAME = "context_compaction"
    private const val SKIPPED_ID_PREFIX = "context_compaction_skipped_"
    private const val DISPLAY_ONLY_METADATA_KEY = "rikkahub_display_only_context_compaction"

    fun createTool(
        compaction: ConversationCompaction,
        tokensBefore: Int? = null,
        tokensAfter: Int? = null,
        triggerReason: GenerationDiagnostics.CompactionReason? = null,
        configuredEngine: CompactionEngine? = null,
        usedEngine: CompactionEngine? = null,
        outcomeReason: CompactionOutcomeReason? = null,
        onlineRounds: Int? = null,
        triggerTokens: Int? = null,
    ): UIMessagePart.Tool = UIMessagePart.Tool(
        toolCallId = "context_compaction_${compaction.createdAt.toEpochMilli()}_${compaction.sourceEndNodeId}",
        toolName = TOOL_NAME,
        input = buildJsonObject {
            put("mode", JsonPrimitive(if (compaction.isAuto) "automatic" else "manual"))
            put("status", JsonPrimitive("success"))
            triggerReason?.let { put("triggerReason", JsonPrimitive(it.name)) }
            configuredEngine?.let { put("configuredEngine", JsonPrimitive(it.name)) }
            usedEngine?.let { put("usedEngine", JsonPrimitive(it.name)) }
            outcomeReason?.let { put("outcomeReason", JsonPrimitive(it.name)) }
            onlineRounds?.let { put("onlineRounds", JsonPrimitive(it)) }
            triggerTokens?.let { put("triggerTokens", JsonPrimitive(it)) }
            tokensBefore?.let { put("tokensBefore", JsonPrimitive(it)) }
            tokensAfter?.let { put("tokensAfter", JsonPrimitive(it)) }
            put("source_token_estimate", JsonPrimitive(compaction.sourceTokenEstimate))
            put("summary_model_id", JsonPrimitive(compaction.summaryModelId.toString()))
            put(
                "retained_raw_tool_calls",
                JsonPrimitive(ContextCompactionPlanner.retainedRawToolCallCount(compaction.summary)),
            )
        }.toString(),
        output = listOf(UIMessagePart.Text(compaction.summary)),
        metadata = buildJsonObject {
            put(DISPLAY_ONLY_METADATA_KEY, JsonPrimitive(true))
        },
    )

    fun createFailureTool(
        automatic: Boolean,
        tokensBefore: Int,
        cancelled: Boolean,
        triggerReason: GenerationDiagnostics.CompactionReason? = null,
        configuredEngine: CompactionEngine? = null,
    ): UIMessagePart.Tool = createStatusTool(
        automatic, if (cancelled) "cancelled" else "failure", tokensBefore,
        triggerReason, configuredEngine, null,
    )

    fun createSkippedTool(
        automatic: Boolean,
        tokensBefore: Int,
        triggerReason: GenerationDiagnostics.CompactionReason,
        configuredEngine: CompactionEngine,
        outcomeReason: CompactionOutcomeReason,
        sourceMessageId: Uuid,
    ): UIMessagePart.Tool = createStatusTool(
        automatic, "skipped", tokensBefore, triggerReason, configuredEngine, outcomeReason,
        toolCallId = "$SKIPPED_ID_PREFIX${sourceMessageId}_${triggerReason}_${outcomeReason}",
    )

    private fun createStatusTool(
        automatic: Boolean,
        status: String,
        tokensBefore: Int,
        triggerReason: GenerationDiagnostics.CompactionReason?,
        configuredEngine: CompactionEngine?,
        outcomeReason: CompactionOutcomeReason?,
        toolCallId: String = "context_compaction_${status}_${Uuid.random()}",
    ): UIMessagePart.Tool = UIMessagePart.Tool(
        toolCallId = toolCallId,
        toolName = TOOL_NAME,
        input = buildJsonObject {
            put("mode", JsonPrimitive(if (automatic) "automatic" else "manual"))
            put("status", JsonPrimitive(status))
            put("tokensBefore", JsonPrimitive(tokensBefore))
            triggerReason?.let { put("triggerReason", JsonPrimitive(it.name)) }
            configuredEngine?.let { put("configuredEngine", JsonPrimitive(it.name)) }
            outcomeReason?.let { put("outcomeReason", JsonPrimitive(it.name)) }
        }.toString(),
        output = listOf(UIMessagePart.Text("Context compaction did not complete.")),
        metadata = buildJsonObject { put(DISPLAY_ONLY_METADATA_KEY, JsonPrimitive(true)) },
    )

    fun isDisplayTool(part: UIMessagePart): Boolean =
        part is UIMessagePart.Tool &&
            part.toolName == TOOL_NAME &&
            part.metadata?.get(DISPLAY_ONLY_METADATA_KEY)?.jsonPrimitive?.booleanOrNull == true

    fun hasDisplayTool(message: UIMessage): Boolean = message.parts.any(::isDisplayTool)

    // A skipped attempt adds a diagnostic line, not a turn boundary or a context change.
    fun hasBoundaryTool(message: UIMessage): Boolean = message.parts.any { part ->
        part is UIMessagePart.Tool && isDisplayTool(part) && !part.toolCallId.startsWith(SKIPPED_ID_PREFIX)
    }

    /** Removes UI-only compaction cards before messages become model input. */
    fun stripDisplayTools(messages: List<UIMessage>): List<UIMessage> = messages.map { message ->
        val requestParts = message.parts.filterNot(::isDisplayTool)
        if (requestParts == message.parts) message else message.copy(parts = requestParts)
    }

    /**
     * Adds the card to the assistant message that immediately preceded the compaction. The
     * operation is idempotent for a specific generated card, so a streaming state update cannot
     * add duplicate cards.
     */
    fun attachToMessage(
        conversation: Conversation,
        messageId: Uuid,
        tool: UIMessagePart.Tool,
    ): Conversation {
        var changed = false
        val updatedNodes = conversation.messageNodes.map { node ->
            val updatedMessages = node.messages.map { message ->
                if (message.id != messageId || message.parts.any { it is UIMessagePart.Tool && it.toolCallId == tool.toolCallId }) {
                    message
                } else {
                    changed = true
                    message.copy(parts = message.parts + tool)
                }
            }
            if (updatedMessages == node.messages) node else node.copy(messages = updatedMessages)
        }
        return if (changed) conversation.copy(messageNodes = updatedNodes) else conversation
    }

    /**
     * Generation requests intentionally omit presentation tools. Preserve an already attached
     * card while copying their latest raw message snapshot back into the conversation.
     */
    fun preserveDisplayTools(previous: UIMessage, replacement: UIMessage): UIMessage {
        /**
         * [replacement] is the request-side streaming snapshot, so it intentionally omits
         * display-only tools. Do not append the cards to its tail: the model can append more
         * reasoning/tool parts to the same assistant message after compaction, which would make
         * the compaction card move to the bottom on every stream update. Record each card's
         * position among the real parts and restore it at that boundary instead.
         */
        val displayEntries = previous.parts.mapIndexedNotNull { index, part ->
            if (!isDisplayTool(part)) return@mapIndexedNotNull null
            index to previous.parts.take(index).count { !isDisplayTool(it) }
        }
        if (displayEntries.isEmpty()) return replacement

        val replacementParts = replacement.parts.filterNot(::isDisplayTool)
        val cardsByRawIndex = displayEntries
            .groupBy { (_, rawIndex) -> rawIndex.coerceAtMost(replacementParts.size) }
            .mapValues { (_, entries) -> entries.map { (index, _) -> previous.parts[index] } }
        val restoredParts = buildList {
            replacementParts.forEachIndexed { rawIndex, part ->
                cardsByRawIndex[rawIndex]?.let(::addAll)
                add(part)
            }
            cardsByRawIndex[replacementParts.size]?.let(::addAll)
        }
        return replacement.copy(parts = restoredParts)
    }
}
