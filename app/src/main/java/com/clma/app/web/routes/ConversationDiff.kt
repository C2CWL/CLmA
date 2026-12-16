package com.clma.app.web.routes

import com.clma.app.web.dto.ConversationDto
import com.clma.app.web.dto.MessageNodeDto

internal data class NodeDiff(
    val nodeIndex: Int,
    val node: MessageNodeDto,
)

/**
 * Streaming optimisation for `/api/conversations/{id}/stream`.
 *
 * Compares the previously sent conversation ([this]) with [current]. When the only change is a
 * single message node being replaced or appended at the end, the index and new content of that
 * node are returned so the stream can send a small `node_update` event. In every other case
 * (different conversation, metadata change, node removed, several nodes changed, or nothing
 * changed at all) the result is null and the stream sends a full `snapshot`.
 */
internal fun ConversationDto.singleNodeDiffOrNull(current: ConversationDto): NodeDiff? {
    val sameConversation = id == current.id &&
        assistantId == current.assistantId &&
        createAt == current.createAt
    if (!sameConversation) return null

    val sameMetadata = title == current.title &&
        chatSuggestions == current.chatSuggestions &&
        isPinned == current.isPinned &&
        customSystemPrompt == current.customSystemPrompt &&
        modeInjectionIds == current.modeInjectionIds &&
        lorebookIds == current.lorebookIds &&
        workspaceCwd == current.workspaceCwd &&
        folderId == current.folderId
    if (!sameMetadata) return null

    // Nodes were removed: a single node update cannot describe that.
    if (messages.size > current.messages.size) return null

    val changed = messages.indices
        .plus(current.messages.indices)
        .distinct()
        .filter { index -> messages.getOrNull(index) != current.messages.getOrNull(index) }

    val index = changed.singleOrNull() ?: return null
    val node = current.messages.getOrNull(index) ?: return null
    return NodeDiff(nodeIndex = index, node = node)
}
