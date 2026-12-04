package com.clma.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.clma.app.data.botmode.routine.RoutineStore
import com.clma.app.data.botmode.routine.nextAt
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.data.model.isBot
import com.clma.app.data.repository.ScheduledJobRepository
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.math.max

private const val TAG = "CronJobScheduler"

/**
 * Schedules / unschedules cron job executions via WorkManager and AlarmManager.
 * Each scheduled job has a unique work name "cron_job_<id>" and an exact alarm
 * set via [AlarmManager.setExactAndAllowWhileIdle] to pierce Doze mode / lock screen.
 *
 * Recurring jobs re-schedule themselves after execution. CronBootReceiver re-arms alarms
 * after reboot, app updates, and exact-alarm permission grants.
 */
class CronJobScheduler(
    private val context: Context,
    private val repo: ScheduledJobRepository,
    private val settingsStore: SettingsStore? = null,
    private val routineStore: RoutineStore? = null,
) {
    private val wm get() = WorkManager.getInstance(context)

    suspend fun schedule(job: ScheduledJobEntity, fromWorker: Boolean = false, recovery: Boolean = false) {
        if (job.scheduleType == com.clma.app.data.botmode.BotRoutineTrigger.SCHEDULE_TYPE) {
            cancel(job.id)
            return
        }
        val nowMs = System.currentTimeMillis()
        if (recovery && isBotAssistant(job)) return
        val isBot = isBotRoutine(job)
        val defaultZone = resolveDefaultZone()
        val state = if (isBot) routineStore?.read()?.routines?.get(job.id) else null
        if (job.scheduleType == "once" && state?.quota != null) return
        val interval = state?.options?.interval
        val basis = if (isBot) maxOf(nowMs, (job.lastRunAtMs ?: 0L) + 1) else nowMs
        val nextRun = if (interval == null) {
            nextRunMs(job, basis, defaultZone)
        } else if (job.enabled && (job.maxRuns == null || job.runsSoFar < job.maxRuns)) {
            val zone = job.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: defaultZone
            interval.nextAt(maxOf(basis, job.startAtUnixMs ?: 0L), zone, job.endAtUnixMs)
        } else null
        if (nextRun == null) {
            if (!persistSchedule(job, terminalJobUpdate(job), recovery)) return
            if (recovery) return // Never cancel another delivery after reconciling a stale snapshot.
            if (fromWorker || isBot) cancelExactAlarm(job.id) else cancel(job.id)
            return
        }
        val updated = job.copy(nextRunAtMs = nextRun)
        if (!persistSchedule(job, updated, recovery)) return
        if (recovery && repo.getById(job.id) != updated) return
        enqueueRegular(job.id, nextRun, fromWorker, isBot, recovery)
    }

    // Recovery preserves an already-computed future slot instead of recomputing it and
    // never cancels an existing delivery. The normal create/edit flow retains REPLACE.
    internal suspend fun rearmPersistedForRecovery(job: ScheduledJobEntity, slot: Long) {
        if (repo.getById(job.id) != job || isBotAssistant(job)) return
        enqueueRegular(job.id, slot, fromWorker = false, isBot = false, recovery = true)
    }

    private suspend fun persistSchedule(before: ScheduledJobEntity, after: ScheduledJobEntity, recovery: Boolean): Boolean =
        if (recovery) repo.updateIfUnchanged(before, after) else repo.updateIfSameScheduleType(after)

    private fun enqueueRegular(jobId: String, nextRun: Long, fromWorker: Boolean, isBot: Boolean, recovery: Boolean) {
        val delayMs = max(0L, nextRun - System.currentTimeMillis())
        val req = OneTimeWorkRequestBuilder<CronJobWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder()
                .putString(CronJobWorker.KEY_JOB_ID, jobId)
                .putLong(CronJobWorker.KEY_SCHEDULED_AT_MS, nextRun)
                .build())
            .apply {
                if (isBot) addTag(botWorkTag(jobId))
                if (recovery) addTag("$CRON_RECOVERY_FALLBACK$jobId")
            }
            .build()
        if (recovery) {
            // A legacy delayed work for an earlier slot may still be ENQUEUED.
            // Use a distinct KEEP key for this exact slot rather than cancelling it.
            wm.enqueueUniqueWork("$CRON_RECOVERY_FALLBACK${jobId}_$nextRun", ExistingWorkPolicy.KEEP, req)
            setExactAlarm(jobId, nextRun)
            return
        }
        if (isBot) {
            // Per-slot work lets the next occurrence reach the overlap gate while this slot runs.
            wm.enqueueUniqueWork("${workNameFor(jobId)}_$nextRun", ExistingWorkPolicy.KEEP, req)
            setExactAlarm(jobId, nextRun)
            return
        }
        // A worker must not REPLACE (cancel) itself while scheduling its successor.
        // A service execution can replace its old fallback with the next slot.
        // External edits also replace both old delivery paths.
        if (!fromWorker) wm.cancelUniqueWork("cron_job_${jobId}_alarm")
        val policy = if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE
        wm.enqueueUniqueWork(workNameFor(jobId), policy, req)
        setExactAlarm(jobId, nextRun)
    }

    /**
     * Trigger a manual fire (trigger_job_now). Distinct work name from the regular schedule
     * + sets KEY_MANUAL=true so the worker skips lastRunAtMs / runs_so_far bumps. Manual
     * fires are bonus — they don't disturb the regular schedule's accounting.
     */
    suspend fun triggerNow(jobId: String) {
        val req = OneTimeWorkRequestBuilder<CronJobWorker>()
            .setInitialDelay(0L, TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder()
                .putString(CronJobWorker.KEY_JOB_ID, jobId)
                .putBoolean(CronJobWorker.KEY_MANUAL, true)
                .build())
            .build()
        if (repo.getById(jobId)?.let { isBotRoutine(it) } == true) wm.enqueue(req)
        else wm.enqueueUniqueWork(manualWorkNameFor(jobId), ExistingWorkPolicy.REPLACE, req)
    }

    fun cancel(jobId: String) {
        wm.cancelUniqueWork(workNameFor(jobId))
        wm.cancelUniqueWork("$CRON_RECOVERY_NAME$jobId")
        wm.cancelAllWorkByTag("$CRON_RECOVERY_FALLBACK$jobId")
        wm.cancelAllWorkByTag(botWorkTag(jobId))
        wm.cancelUniqueWork("cron_job_${jobId}_alarm")
        cancelExactAlarm(jobId)
    }

    suspend fun scheduleAllEnabled() {
        repo.getEnabled().forEach { schedule(it) }
    }

    private suspend fun isBotRoutine(job: ScheduledJobEntity): Boolean =
        job.mode == "llm" && isBotAssistant(job)

    private suspend fun isBotAssistant(job: ScheduledJobEntity): Boolean =
        settingsStore?.settingsFlow?.first { !it.init }?.assistants
            ?.any { it.isBot && it.id.toString() == job.assistantId } == true

    private fun resolveDefaultZone(): ZoneId {
        val customTz = settingsStore?.settingsFlow?.value?.customTimezone
        return customTz?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
    }

    private fun getAlarmPendingIntent(jobId: String, scheduledAtMs: Long? = null): PendingIntent {
        val intent = Intent(context, CronAlarmReceiver::class.java).apply {
            action = CronAlarmReceiver.ACTION_CRON_ALARM
            putExtra(CronAlarmReceiver.KEY_JOB_ID, jobId)
            scheduledAtMs?.let { putExtra(CronJobWorker.KEY_SCHEDULED_AT_MS, it) }
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, jobId.hashCode(), intent, flags)
    }

    private fun setExactAlarm(jobId: String, triggerAtMs: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = getAlarmPendingIntent(jobId, triggerAtMs)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to schedule exact alarm for job $jobId", e)
        }
    }

    internal fun cancelExactAlarm(jobId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = getAlarmPendingIntent(jobId)
        try {
            alarmManager.cancel(pendingIntent)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to cancel exact alarm for job $jobId", e)
        }
    }

    private fun botWorkTag(jobId: String) = "bot_routine_slots_$jobId"
    private fun workNameFor(jobId: String) = "cron_job_$jobId"
    private fun manualWorkNameFor(jobId: String) = "cron_job_${jobId}_manual"

    companion object {
        /**
         * Compute the next fire time given [nowMs]. Returns null if the job will never
         * fire again (disabled, max_runs reached, end_at past, once already fired).
         *
         * Pure function — no side effects, no Room access. Lives in the companion so
         * tests + the boot receiver can call it without instantiating a scheduler.
         */
        fun nextRunMs(
            job: ScheduledJobEntity,
            nowMs: Long,
            defaultZone: ZoneId = ZoneId.systemDefault(),
        ): Long? {
            if (!job.enabled) return null
            if (job.maxRuns != null && job.runsSoFar >= job.maxRuns) return null
            if (job.endAtUnixMs != null && nowMs > job.endAtUnixMs) return null

            return when (job.scheduleType) {
                "once" -> {
                    val at = job.atUnixMs ?: return null
                    if (job.lastRunAtMs != null) null else at
                }
                "cron" -> {
                    val expr = job.cronExpression ?: return null
                    val zone = job.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: defaultZone
                    val cron = CronExpressionParser.parse(expr).getOrNull() ?: return null
                    val basisMs = max(nowMs, job.startAtUnixMs ?: 0L) - 1L
                    val basisZdt = Instant.ofEpochMilli(basisMs).atZone(zone)
                    val nextZdt = CronExpressionParser.nextExecution(cron, basisZdt) ?: return null
                    val next = nextZdt.toInstant().toEpochMilli()
                    if (job.endAtUnixMs != null && next > job.endAtUnixMs) null else next
                }
                else -> null
            }
        }

        /**
         * Pure. Decides what to persist when [nextRunMs] returned null (schedule() is about
         * to [cancel] the job's WorkManager work). Every other reason nextRunMs returns null
         * (disabled, max_runs reached, end_at past, a "once" job that already fired) already
         * has `enabled` reflecting reality by the time schedule() runs. An unparseable cron
         * expression does not: cron_expression validation was tightened after some jobs may
         * have been persisted (e.g. an out-of-range "@every 90m"), so a pre-existing row can
         * newly fail to parse. Without this, schedule() would cancel the work forever while
         * the job row still shows enabled=true, silently zombied with no way to tell.
         */
        internal fun terminalJobUpdate(job: ScheduledJobEntity): ScheduledJobEntity {
            val unparseable = job.scheduleType == "cron" && job.cronExpression != null &&
                CronExpressionParser.parse(job.cronExpression).isFailure
            return job.copy(
                nextRunAtMs = null,
                enabled = if (unparseable) false else job.enabled,
            )
        }
    }
}
