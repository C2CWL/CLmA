// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/decider/room-routing.ts, server/host/room-routing-input.ts, docs/decision-model.md
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.queue

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
enum class ChannelResponder { EVERYONE, LEAD, AUTO }

internal const val DEFAULT_CHANNEL_TIMEOUT_MINUTES = 5
internal val CHANNEL_TIMEOUT_MINUTES = 1..1440
internal const val CHANNEL_ROUTING_TIMEOUT_MS = 1_500L

/** Explicit mentions override the channel rule. The first member is the default lead. */
internal fun channelLead(members: List<Uuid>, selected: Uuid?): Uuid? =
    selected?.takeIf { it in members } ?: members.firstOrNull()

internal suspend fun selectChannelResponders(
    members: List<Uuid>,
    explicit: List<Uuid>,
    rule: ChannelResponder,
    lead: Uuid?,
    decide: suspend () -> Int?,
    routingTimeoutMs: Long = CHANNEL_ROUTING_TIMEOUT_MS,
): List<Uuid> {
    if (explicit.isNotEmpty()) return explicit
    if (rule == ChannelResponder.EVERYONE || members.size < 2) return members
    val fallback = listOfNotNull(channelLead(members, lead))
    if (rule == ChannelResponder.LEAD) return fallback
    val choice = withTimeoutOrNull(routingTimeoutMs) {
        try {
            decide()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    // 0 represents a request that needs every member. Other choices are one-based.
    return if (choice == 0) members else listOfNotNull(choice?.let { members.getOrNull(it - 1) })
        .ifEmpty { fallback }
}

internal fun parseChannelChoice(answer: String, memberCount: Int): Int? {
    val fields = answer.trim().split(Regex("\\s+"))
    if (fields.size != 2) return null
    val choice = fields[0].toIntOrNull()?.takeIf { it in 0..memberCount } ?: return null
    val confidence = fields[1].toDoubleOrNull()?.takeIf { it in 0.6..1.0 } ?: return null
    return choice
}
