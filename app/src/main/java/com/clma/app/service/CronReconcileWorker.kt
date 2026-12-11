package com.clma.app.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.WorkerParameters
import androidx.work.await
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.data.db.entity.sameScheduleState
import com.clma.app.data.db.entity.ScheduledJobRunEntity
import com.clma.app.data.model.isBot
import com.clma.app.data.repository.ScheduledJobRepository
import com.clma.app.data.repository.ScheduledJobRunRepository
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Low-frequency recovery for the ordinary user scheduler. AlarmManager/delayed work
 * remain the primary delivery paths; periodic work cannot promise timing in Doze,
 * OEM background restriction, or Android force-stop.
 */
class CronReconcileWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val scheduler: CronJobScheduler by inject()
    private val repo: ScheduledJobRepository by inject()
    private val runs: ScheduledJobRunRepository by inject()
    private val settingsStore: SettingsStore by inject()
    private val wm get() = WorkManager.getInstance(applicationContext)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val settings = settingsStore.settingsFlowRaw.first()
            val bots = settings.assistants.filter { it.isBot }.mapTo(hashSetOf()) { it.id.toString() }
            val zone = settings.customTimezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
            for (job in repo.getEnabled()) {
                if (!job.supportsCronReconciliation(job.assistantId in bots)) continue
                reconcile(job, System.currentTimeMillis(), zone)
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Scheduled job reconciliation deferred", error)
            Result.retry()
        }
    }

    private suspend fun reconcile(job: ScheduledJobEntity, now: Long, zone: ZoneId) {
        val overdue = job.reconciliationCursor()?.let { now - it > CRON_RECOVERY_DELIVERY_GRACE_MS } == true
        if (isCronJobRunning(job.id) || hasPendingDelivery(job.id, overdue)) return
        if (!job.sameScheduleState(repo.getById(job.id))) return
        val cursor = job.reconciliationCursor()
        val prior = cursor?.let { runs.getForSlot(job.id, it) }
        // The presence of a claim is enough to prevent a repeat, whether or not
        // the old process reached an external effect. Wait before settling a fresh claim.
        if (prior != null && !recoveryCanSettle(prior, now)) return
        if (prior != null && prior.finishedAtMs == null) {
            if (!withCronMaintenanceClaim(job.id) {
                runs.finishStrandedRecovery(prior.id, now - CRON_RECOVERY_STALE_MS, now)
            }) return
        }
        val consumedOnce = job.scheduleType == "once" && (prior != null || job.lastRunAtMs != null)
        val successes = if (job.maxRuns == null) job.runsSoFar else runs.countSuccessful(job.id)
        if (consumedOnce || job.endAtUnixMs?.let { now > it } == true || job.maxRuns?.let { successes >= it } == true) {
            withCronMaintenanceClaim(job.id) {
                repo.updateIfUnchanged(job, job.copy(enabled = false, nextRunAtMs = null, runsSoFar = successes,
                    lastRunAtMs = prior?.startedAtMs?.let { maxOf(it, job.lastRunAtMs ?: it) } ?: job.lastRunAtMs))
            }
            return
        }
        if (cursor == null) {
            // No durable slot (for example, process exit between adding the row and enqueuing it).
            // Arm the next regular occurrence; do not fabricate history.
            scheduler.schedule(job, recovery = true)
            return
        }
        if (cursor > now) {
            if (job.nextRunAtMs == cursor) scheduler.rearmPersistedForRecovery(job, cursor)
            else scheduler.schedule(job, recovery = true)
            return
        }

        val eligible = if (prior != null && job.catchup == "fire_once") emptyList() else
            dueCronRecoverySlots(job, now, zone).filter { slot -> runs.getForSlot(job.id, slot) == null }
        if (eligible.isNotEmpty()) {
            if (!job.sameScheduleState(repo.getById(job.id)) || isCronJobRunning(job.id)) return
            enqueue(job, eligible)
            return
        }

        // Skip-policy or already claimed cursor: arm a future occurrence without executing it.
        // Atomic compare-and-set preserves a simultaneous user pause/edit or worker advance.
        val next = CronJobScheduler.nextRunMs(job, now + 1L, zone)
        val updated = if (next == null) CronJobScheduler.terminalJobUpdate(job) else job.copy(nextRunAtMs = next)
        val settled = updated.copy(runsSoFar = successes, lastRunAtMs = prior?.startedAtMs
            ?.let { maxOf(it, job.lastRunAtMs ?: it) } ?: job.lastRunAtMs)
        var changed = false
        if (!withCronMaintenanceClaim(job.id) {
            changed = repo.updateIfUnchanged(job, settled)
            if (changed && prior == null && job.scheduleType == "cron" && job.catchup == "skip") {
                runs.insert(ScheduledJobRunEntity(
                    id = Uuid.random().toString(), jobId = job.id, mode = job.mode, scheduledAtMs = cursor,
                    startedAtMs = now, finishedAtMs = now, outcome = "skipped_catchup", conversationId = null,
                    errorMessage = null,
                ))
                runs.trim(job.id, historyRetentionFor(job.maxRuns))
            }
        }) return
        if (changed && next != null) scheduler.rearmPersistedForRecovery(settled, next)
    }

    private suspend fun hasPendingDelivery(jobId: String, overdue: Boolean): Boolean {
        suspend fun active(name: String, allowOverduePending: Boolean): Boolean =
            wm.getWorkInfosForUniqueWorkFlow(name).first().any { info ->
                !info.state.isFinished && (!allowOverduePending || info.state != WorkInfo.State.ENQUEUED)
            }
        if (active("$CRON_RECOVERY_NAME$jobId", false) || active("cron_job_${jobId}_manual", false)) return true
        val boot = WorkQuery.Builder.fromUniqueWorkNames(
            (0 until CRON_RECOVERY_FIRE_CAP).map { "cron_job_${jobId}_catchup_$it" },
        ).addStates(listOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED)).build()
        if (wm.getWorkInfosFlow(boot).first().isNotEmpty()) return true
        // A still-running legacy worker always wins. An ENQUEUED delivery long past its
        // persisted deadline may survive on disk even if Android dropped the underlying job;
        // the new attempt uses the same slot, so the execution/replay guards pick one winner.
        val rearmed = wm.getWorkInfosByTagFlow("$CRON_RECOVERY_FALLBACK$jobId").first().any { info ->
            !info.state.isFinished && (!overdue || info.state != WorkInfo.State.ENQUEUED)
        }
        return rearmed || active("cron_job_$jobId", overdue) || active("cron_job_${jobId}_alarm", overdue)
    }

    private suspend fun enqueue(job: ScheduledJobEntity, slots: List<Long>) {
        // KEEP prevents repeat reconciliation from replacing in-flight recovery. A serial chain
        // avoids racing the job's existing no-overlap gate when more than one slot was missed.
        val revision = recoveryRevision(job)
        val requests = slots.mapIndexed { index, slot ->
            OneTimeWorkRequestBuilder<CronJobWorker>()
                .setInputData(Data.Builder()
                    .putString(CronJobWorker.KEY_JOB_ID, job.id)
                    .putLong(CronJobWorker.KEY_SCHEDULED_AT_MS, slot)
                    .putBoolean(CronJobWorker.KEY_CATCHUP, true)
                    .putString(CRON_RECOVERY_REVISION, revision)
                    .putBoolean(CRON_RECOVERY_FINAL, index == slots.lastIndex)
                    .build())
                .build()
        }
        var chain = wm.beginUniqueWork("$CRON_RECOVERY_NAME${job.id}", ExistingWorkPolicy.KEEP, requests.first())
        for (request in requests.drop(1)) chain = chain.then(request)
        chain.enqueue().await()
    }

    companion object {
        private const val TAG = "CronReconcileWorker"
        private const val WORK_NAME = "cron_reconcile_watchdog_v1"
        private const val CRON_RECOVERY_DELIVERY_GRACE_MS = 15L * 60_000L

        /** Do not keep waking Android when there are no enabled ordinary timers. */
        fun observe(context: Context, scope: CoroutineScope, repo: ScheduledJobRepository, settings: SettingsStore) {
            scope.launch(Dispatchers.IO) {
                kotlinx.coroutines.flow.combine(repo.observeAll(), settings.settingsFlowRaw) { jobs, snapshot ->
                    val bots = snapshot.assistants.filter { it.isBot }.mapTo(hashSetOf()) { it.id.toString() }
                    jobs.any { it.supportsCronReconciliation(it.assistantId in bots) }
                }.distinctUntilChanged().collect { needed ->
                    val manager = WorkManager.getInstance(context)
                    if (needed) {
                        val request = PeriodicWorkRequestBuilder<CronReconcileWorker>(15L, TimeUnit.MINUTES)
                            .setInitialDelay(15L, TimeUnit.MINUTES)
                            .build()
                        manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
                    } else {
                        manager.cancelUniqueWork(WORK_NAME)
                    }
                }
            }
        }
    }
}
