// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/routes/inbox.ts, server/host/person-inbox.ts, server/routes/threads.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.inbox

import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.model.Conversation
import com.clma.app.service.PendingToolInteractions
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

data class StoredInboxThread(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val lastNode: String,
    val mayHavePending: Boolean,
)

internal data class InboxThread(
    val id: Uuid,
    val assistantId: Uuid,
    val title: String,
    val updatedAt: Long,
    val lastNode: String,
    val pending: List<UIMessagePart.Tool>,
    val running: Boolean = false,
) {
    val activity: InboxActivity
        get() = InboxActivity(updatedAt, lastNode, pending.map { it.toolCallId })
}

internal fun Conversation.toInboxThread(running: Boolean) = InboxThread(
    id = id,
    assistantId = assistantId,
    title = title,
    updatedAt = updateAt.toEpochMilli(),
    lastNode = messageNodes.lastOrNull()?.let { "${it.id}:${it.selectIndex}" }.orEmpty(),
    pending = PendingToolInteractions.pendingTools(messageNodes.mapNotNull { it.messages.getOrNull(it.selectIndex) }),
    running = running,
)

@Serializable
data class InboxActivity(val updatedAt: Long, val lastNode: String, val pendingIds: List<String>)

@Serializable
data class InboxSnooze(
    val assistantId: String,
    val untilMs: Long?,
    val activity: InboxActivity,
) {
    fun isActive(now: Long, current: InboxActivity): Boolean =
        if (untilMs != null) now < untilMs else current == activity
}
