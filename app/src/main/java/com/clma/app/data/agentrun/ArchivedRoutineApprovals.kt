package com.clma.app.data.agentrun

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Read-only view of old approval rows. This cannot create, renew, or resume any run. */
internal class ArchivedRoutineApprovals private constructor(private val records: List<WaitingRecord>) {
    @Serializable
    private data class WaitingRecord(
        val ledgerId: String? = null,
        val parkedAtMs: Long,
        val expiresAtMs: Long,
        val resuming: Boolean = false,
    )

    fun isWaiting(ledgerId: String, nowMs: Long): Boolean = records.any { record ->
        record.ledgerId == ledgerId && !record.resuming &&
            record.parkedAtMs in 0L..nowMs && nowMs < record.expiresAtMs &&
            nowMs - record.parkedAtMs < APPROVAL_TTL_MS
    }

    companion object {
        // Also bound a malformed or tampered historical expiry to the former 24-hour approval window.
        private const val APPROVAL_TTL_MS = 24L * 60L * 60_000L
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(raw: String?): ArchivedRoutineApprovals = ArchivedRoutineApprovals(
            raw?.let { runCatching { json.decodeFromString<List<WaitingRecord>>(it) }.getOrNull() }.orEmpty(),
        )
    }
}
