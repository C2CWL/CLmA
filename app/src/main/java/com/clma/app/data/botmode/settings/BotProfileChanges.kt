// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/profile-requests.ts, server/profile-versions.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.settings

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
internal data class ProfileText(val soul: String, val description: String) {
    fun applyTo(profile: BotProfile) = profile.copy(soul = soul, description = description)
}

internal fun BotProfile.profileText() = ProfileText(soul, description)

@Serializable
internal data class ProfileChange(
    val before: ProfileText,
    val after: ProfileText,
    val reason: String = "",
    val baseVersion: String? = null,
    val id: String = Uuid.random().toString(),
    val timeMs: Long = System.currentTimeMillis(),
    val kind: ProfileChangeKind = ProfileChangeKind.MANUAL,
)

@Serializable
internal enum class ProfileChangeKind { MANUAL, APPROVED, UNDO }

@Serializable
internal data class ProfileChanges(
    val proposals: List<ProfileChange> = emptyList(),
    val history: List<ProfileChange> = emptyList(),
) {
    val version: String? get() = history.firstOrNull()?.id

    fun record(change: ProfileChange) = copy(history = (listOf(change) + history).take(30))
}

internal enum class ProfileAction { APPROVE, DISMISS, UNDO }
