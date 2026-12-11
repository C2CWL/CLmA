package com.clma.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Persisted retired event job type. Keep it excluded without starting its old runtime. */
internal const val RETIRED_EVENT_SCHEDULE_TYPE = "event"

/**
 * A persistent scheduled job. Two modes (llm / direct) and three timing types (once / cron / event).
 *
 * v20 → v21 migration:
 *  - Adds: mode, actionsJson, cronExpression, timezone, startAtUnixMs, endAtUnixMs,
 *    maxRuns, runsSoFar, catchup, description, tags
 *  - Translates rows with scheduleType='interval' to scheduleType='cron' with
 *    cronExpression='@every Ns'. intervalSeconds is kept for read-only history but
 *    never written to by post-v21 code.
 *  - prompt becomes nullable to accommodate mode='direct' rows.
 */
@Entity(tableName = "scheduled_jobs", indices = [Index(value = ["enabled"])])
data class ScheduledJobEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** Required iff mode='llm'. Nullable since v21 (mode='direct' has no prompt). */
    val prompt: String? = null,
    val assistantId: String,
    /** "once" | "cron" | "event" (Bot library only). v20's "interval" rows migrate to "cron" + "@every Ns". */
    val scheduleType: String,
    val atUnixMs: Long? = null,
    /** v20→v21 migrated to cron_expression='@every Ns'. Read-only history; never written. */
    val intervalSeconds: Int? = null,
    val enabled: Boolean = true,
    val createdAtMs: Long,
    val lastRunAtMs: Long? = null,
    val nextRunAtMs: Long? = null,

    @ColumnInfo(defaultValue = "'llm'")
    val mode: String = "llm",                       // "llm" | "direct"
    val actionsJson: String? = null,                // JSON array; required iff mode='direct'
    val cronExpression: String? = null,             // cron expression or encoded Bot event trigger
    val timezone: String? = null,                   // optional IANA id; null = device default
    val startAtUnixMs: Long? = null,                // optional, cron only
    val endAtUnixMs: Long? = null,                  // optional, cron only
    val maxRuns: Int? = null,                       // optional, cron only — successful fires
    @ColumnInfo(defaultValue = "0")
    val runsSoFar: Int = 0,
    @ColumnInfo(defaultValue = "'fire_once'")
    val catchup: String = "fire_once",              // "skip" | "fire_once" | "fire_all"
    val description: String? = null,                // optional, ≤500 chars
    val tags: String? = null,                       // optional comma-joined ids
    /** Configured chat model UUID. Null follows the assistant’s normal model selection. */
    val modelId: String? = null,
)

/** A model edit does not invalidate or rearm an already scheduled delivery. */
internal fun ScheduledJobEntity.sameScheduleState(other: ScheduledJobEntity?): Boolean =
    other != null && this == other.copy(modelId = modelId)
