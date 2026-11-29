// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/routes/threads.ts, server/thread-snooze.test.ts, server/host/person-waits.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.inbox

import kotlinx.serialization.Serializable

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

@Serializable
internal data class PersonFollowUp(
    val id: String,
    val assistantId: String,
    val person: String,
    val subject: String,
    val dueAt: Long,
    val lastUserMessage: String?,
    val reminded: Boolean = false,
) {
    fun isWaiting(currentUserMessage: String): Boolean =
        lastUserMessage == null || lastUserMessage == currentUserMessage
}
