package com.clma.app.service

import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.data.db.entity.ScheduledJobRunEntity
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.ZoneId

internal const val CRON_RECOVERY_NAME = "cron_reconcile_"
internal const val CRON_RECOVERY_FALLBACK = "cron_rearm_"
internal const val CRON_RECOVERY_FINAL = "cron_recovery_final"
internal const val CRON_RECOVERY_REVISION = "cron_recovery_revision"
internal const val CRON_RECOVERY_STALE_MS = 30L * 60_000L
internal const val CRON_RECOVERY_FIRE_CAP = 20 // Same deliberate cap as boot catch-up.

internal fun ScheduledJobEntity.supportsCronReconciliation(isBot: Boolean): Boolean =
    enabled && !isBot && (scheduleType == "once" || scheduleType == "cron")

/** Existing scheduled data remains authoritative; the watchdog does not invent a new slot. */
internal fun ScheduledJobEntity.reconciliationCursor(): Long? =
    nextRunAtMs ?: atUnixMs.takeIf { scheduleType == "once" && lastRunAtMs == null }

/**
 * A legacy worker without a timestamp may use only the persisted, currently due slot.
 * An explicit regular alarm for an older (or now future) cursor is superseded.
 */
internal fun regularCronDeliverySlot(job: ScheduledJobEntity, enqueued: Long?, now: Long): Long? =
    job.reconciliationCursor()?.takeIf { it in 1..now && (enqueued == null || it == enqueued) }

/** Used for oldest-first recovery; retries use the original timestamps, not a newly generated 'now'. */
internal fun dueCronRecoverySlots(job: ScheduledJobEntity, now: Long, zone: ZoneId): List<Long> {
    if (!job.enabled || job.endAtUnixMs?.let { now > it } == true ||
        job.maxRuns?.let { job.runsSoFar >= it } == true
    ) return emptyList()
    val cursor = job.reconciliationCursor()?.takeIf { it in 1..now } ?: return emptyList()
    if (job.scheduleType == "once") return listOf(cursor).takeIf { job.lastRunAtMs == null && job.atUnixMs == cursor }.orEmpty()
    if (job.scheduleType != "cron") return emptyList()
    val count = when (job.catchup) {
        "fire_once" -> 1
        "fire_all" -> CRON_RECOVERY_FIRE_CAP
        else -> return emptyList()
    }
    // A legacy/stale cursor that does not match the current recurrence is never fired.
    if (CronJobScheduler.nextRunMs(job, cursor, zone) != cursor) return emptyList()
    return buildList(count) {
        var slot = cursor
        repeat(count) {
            add(slot)
            if (slot == Long.MAX_VALUE) return@buildList
            slot = CronJobScheduler.nextRunMs(job, slot + 1L, zone)?.takeIf { it in (slot + 1L)..now }
                ?: return@buildList
        }
    }
}

/** Quota/approval flows are deliberately not resumed by ordinary cron reconciliation. */
internal fun recoveryCanSettle(row: ScheduledJobRunEntity, now: Long): Boolean =
    row.outcome !in setOf("waiting_quota", "awaiting_approval") &&
        (row.finishedAtMs != null || row.startedAtMs < now - CRON_RECOVERY_STALE_MS)

/** A queued recovery cannot act against an edited prompt/action/schedule. Never persist the original payload here. */
internal fun recoveryRevision(job: ScheduledJobEntity): String {
    val digest = MessageDigest.getInstance("SHA-256")
    for (value in listOf(job.id, job.assistantId, job.name, job.createdAtMs, job.scheduleType, job.mode,
        job.prompt, job.actionsJson, job.cronExpression, job.timezone, job.atUnixMs, job.startAtUnixMs,
        job.endAtUnixMs, job.maxRuns, job.catchup)) {
        val bytes = value?.toString()?.encodeToByteArray()
        digest.update(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(bytes?.size ?: -1).array())
        if (bytes != null) digest.update(bytes)
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal fun acceptsCronRecovery(job: ScheduledJobEntity, isBot: Boolean, slot: Long?, revision: String, now: Long): Boolean =
    job.supportsCronReconciliation(isBot) && slot != null && slot in 1..now && recoveryRevision(job) == revision
