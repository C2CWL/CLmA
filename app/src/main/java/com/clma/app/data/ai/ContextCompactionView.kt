package com.clma.app.data.ai

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.ConversationCompaction
import com.clma.app.data.model.MessageNode
import com.clma.app.data.model.toMessageNode
import java.security.MessageDigest
import kotlin.time.toKotlinInstant
import kotlin.uuid.Uuid

data class CompactedMessageView(
    val messages: List<UIMessage>,
    val compaction: ConversationCompaction?,
    val rawTailStartIndex: Int,
    /** Present only for the request that created a new automatic compaction. */
    val newlyCreatedAutoCompaction: ConversationCompaction? = null,
    val newlyCreatedAutoCompactionTool: UIMessagePart.Tool? = null,
)

object ContextCompactionView {
    /**
     * Builds the synthetic summary message with an identity stable across every request built
     * from the same [compaction], instead of the fresh random id / wall-clock createdAt that
     * `UIMessage.user()` defaults to. The original summary timestamp also gives request
     * transformers a stable input.
     */
    internal fun summaryMessage(compaction: ConversationCompaction): UIMessage =
        UIMessage.user(compaction.summary).let { message ->
            if (compaction.nativeContext != null) message.copy(parts = emptyList()) else message
        }.copy(
            nativeResponsesContext = compaction.nativeContext,
            createdAt = compaction.createdAt.toKotlinInstant()
                .toLocalDateTime(TimeZone.currentSystemDefault()),
            // sourceEndNodeId is a MessageNode id, never a message id, so reusing it as this
            // synthetic message's id cannot collide with a real message's id.
            id = compaction.sourceEndNodeId,
            // 由程序生成而非用户输入: 因此它不参与模板变量替换(TemplateTransformer 跳过
            // 合成消息), 也不会被消息条数上限裁掉
            // (见 limitContextPreservingLeadingSynthetic)。
            isSynthetic = true,
        )

    fun build(
        conversation: Conversation,
        compaction: ConversationCompaction?,
    ): CompactedMessageView {
        if (compaction == null) return rawView(conversation)

        val sourceEndIndex = conversation.messageNodes.indexOfFirst {
            it.id == compaction.sourceEndNodeId
        }
        val resolvedTailStartIndex = compaction.tailStartNodeId?.let { tailStartNodeId ->
            conversation.messageNodes.indexOfFirst { it.id == tailStartNodeId }
        }
        // A non-null tailStartNodeId that no longer resolves (its node was deleted) falls back
        // to sourceEndIndex + 1, same as a null tailStartNodeId: the next node simply becomes
        // the tail start rather than invalidating the whole compaction.
        val tailStartIndex = resolvedTailStartIndex?.takeIf { it >= 0 } ?: (sourceEndIndex + 1)
        if (
            sourceEndIndex < 0 ||
            tailStartIndex != sourceEndIndex + 1 ||
            tailStartIndex !in 0..conversation.messageNodes.size
        ) {
            return rawView(conversation)
        }

        val fingerprint = compaction.sourcePrefixFingerprint
        if (fingerprint != null && fingerprint != sourcePrefixFingerprint(
                conversation.messageNodes, tailStartIndex, includeContent = fingerprint.startsWith(CONTENT_FINGERPRINT_PREFIX),
            )
        ) {
            return rawView(conversation)
        }

        return CompactedMessageView(
            messages = ContextCompactionPresentation.stripDisplayTools(
                listOf(summaryMessage(compaction)) +
                    conversation.currentMessages.drop(tailStartIndex),
            ),
            compaction = compaction,
            rawTailStartIndex = tailStartIndex,
        )
    }

    /**
     * Request view for regenerating at [endExclusive] (an index into [Conversation.messageNodes],
     * exclusive). Returns null when the stored compaction does not apply to that range, in which
     * case the caller keeps its raw behaviour.
     */
    fun buildForRange(
        conversation: Conversation,
        compaction: ConversationCompaction?,
        endExclusive: Int,
    ): CompactedMessageView? {
        val view = build(conversation, compaction)
        if (view.compaction == null) return null
        // rawTailStartIndex > endExclusive means the regenerated node sits inside the compacted
        // prefix; clearCompactionIfPrefixChanged already clears the compaction in that case, so
        // this check is only a defensive fallback.
        if (endExclusive !in view.rawTailStartIndex..conversation.messageNodes.size) return null

        return view.copy(
            messages = ContextCompactionPresentation.stripDisplayTools(
                listOf(summaryMessage(view.compaction)) +
                    conversation.currentMessages.subList(view.rawTailStartIndex, endExclusive),
            ),
        )
    }

    /**
     * Merges a generation result produced from a compacted context back into the complete
     * conversation. The synthetic summary is request-only and must never become a message node.
     */
    fun mergeGeneratedMessages(
        conversation: Conversation,
        view: CompactedMessageView,
        generatedMessages: List<UIMessage>,
    ): Conversation {
        require(view.compaction != null) { "A compacted view is required" }

        val inputSize = view.messages.size
        val nodes = conversation.messageNodes.toMutableList()
        // message id -> (nodeIndex, messageIndex), built once instead of the nested
        // `nodes.indexOfFirst { node -> node.messages.any { ... } }` scan this replaced (O(tail
        // x totalNodes) per streamed chunk, issue #109). First occurrence wins, matching
        // indexOfFirst. Kept in sync below whenever a node gains a message or a node is appended,
        // so a later generated message in this same call can still resolve against it.
        val locationByMessageId = HashMap<Uuid, Pair<Int, Int>>()
        nodes.forEachIndexed { nodeIndex, node ->
            node.messages.forEachIndexed { messageIndex, storedMessage ->
                locationByMessageId.putIfAbsent(storedMessage.id, nodeIndex to messageIndex)
            }
        }
        generatedMessages.forEachIndexed { index, message ->
            val location = locationByMessageId[message.id]
            if (location != null) {
                val (nodeIndex, messageIndex) = location
                val node = nodes[nodeIndex]
                val replacement = ContextCompactionPresentation.preserveDisplayTools(
                    previous = node.messages[messageIndex],
                    replacement = message,
                )
                if (node.messages[messageIndex] != replacement) {
                    nodes[nodeIndex] = node.copy(
                        messages = node.messages.toMutableList().apply {
                            this[messageIndex] = replacement
                        },
                    )
                }
            } else if (index >= inputSize) {
                // The generated list is [summary] + tail, so generated index i >= 1 corresponds
                // to node view.rawTailStartIndex + i - 1. On the normal (non-regenerate) path the
                // view's tail always runs to the end of the conversation, so this always lands
                // past the last node and falls through to the append below - byte-identical to
                // before this was made positional for the regenerate case.
                val boundaryNodeIndex = view.rawTailStartIndex + index - 1
                if (boundaryNodeIndex <= nodes.lastIndex) {
                    val node = nodes[boundaryNodeIndex]
                    val newMessages = node.messages + message
                    nodes[boundaryNodeIndex] = node.copy(
                        messages = newMessages,
                        selectIndex = newMessages.lastIndex,
                    )
                    locationByMessageId.putIfAbsent(message.id, boundaryNodeIndex to newMessages.lastIndex)
                } else {
                    nodes += message.toMessageNode()
                    locationByMessageId.putIfAbsent(message.id, nodes.lastIndex to 0)
                }
            }
        }

        return conversation.copy(messageNodes = nodes)
    }

    private fun rawView(conversation: Conversation) = CompactedMessageView(
        messages = ContextCompactionPresentation.stripDisplayTools(conversation.currentMessages),
        compaction = null,
        rawTailStartIndex = 0,
    )

    private const val CONTENT_FINGERPRINT_PREFIX = "v2:"

    /** Older records used ordered IDs only. New records also identify the flattened source. */
    internal fun sourcePrefixFingerprint(
        nodes: List<MessageNode>,
        endExclusive: Int,
        includeContent: Boolean = true,
    ): String? {
        if (endExclusive !in 1..nodes.size) return null
        val digest = MessageDigest.getInstance("SHA-256")
        for (index in 0 until endExclusive) {
            val node = nodes[index]
            val selected = node.messages.getOrNull(node.selectIndex) ?: return null
            digest.update("${node.id}:${selected.id}\n".encodeToByteArray())
            if (includeContent) {
                val text = sourceContent(selected).encodeToByteArray()
                digest.update("${text.size}:".encodeToByteArray())
                digest.update(text)
            }
        }
        val prefix = if (includeContent) CONTENT_FINGERPRINT_PREFIX else ""
        return prefix + digest.digest().toHexString()
    }

    private fun sourceContent(message: UIMessage): String = buildString {
        append(ContextCompactionPlanner.sourceText(message))
        fun appendAttachment(part: UIMessagePart) {
            val url = when (part) {
                is UIMessagePart.Image -> part.url
                is UIMessagePart.Video -> part.url
                is UIMessagePart.Audio -> part.url
                is UIMessagePart.Document -> part.url
                is UIMessagePart.Tool -> {
                    if (!ContextCompactionPresentation.isDisplayTool(part)) part.output.forEach(::appendAttachment)
                    null
                }
                else -> null
            }
            if (url != null) append("\n${url.length}:$url")
        }
        message.parts.forEach(::appendAttachment)
    }

    /** (node id, selected message id) for every node up to and including the compaction's source-end node, or null if that node is absent. */
    fun compactedPrefixSignature(
        nodes: List<MessageNode>,
        compaction: ConversationCompaction,
    ): List<Pair<Uuid, Uuid>>? {
        val end = nodes.indexOfFirst { it.id == compaction.sourceEndNodeId }
        if (end < 0) return null
        return nodes.take(end + 1).map { it.id to it.currentMessage.id }
    }

    /** True when [after] still carries the exact compacted prefix that [before] had. */
    fun compactedPrefixUnchanged(
        compaction: ConversationCompaction,
        before: List<MessageNode>,
        after: List<MessageNode>,
    ): Boolean {
        val expected = compactedPrefixSignature(before, compaction) ?: return false
        if (compactedPrefixSignature(after, compaction) != expected) return false
        return expected.indices.all { i ->
            val previous = before[i].currentMessage
            val next = after[i].currentMessage
            previous.parts == next.parts && previous.role == next.role ||
                sourceContent(previous) == sourceContent(next)
        }
    }
}
