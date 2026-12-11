package com.clma.app.service

import com.clma.app.data.db.entity.RETIRED_EVENT_SCHEDULE_TYPE
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.clma.app.data.ai.ScheduledJobModelPins
import com.clma.app.data.ai.scheduledJobModel
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Data
import androidx.work.ListenableWorker.Result
import com.clma.app.service.CronJobWorker.Companion.CHANNEL_ID
import com.clma.app.service.CronJobWorker.Companion.KEY_EXPIRE_CONVERSATION
import com.clma.app.service.CronJobWorker.Companion.KEY_JOB_ID
import com.clma.app.service.CronJobWorker.Companion.KEY_MANUAL
import com.clma.app.service.CronJobWorker.Companion.KEY_RESUME_CONVERSATION
import com.clma.app.service.CronJobWorker.Companion.KEY_SCHEDULED_AT_MS
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.RouteActivity
import com.clma.app.data.agentrun.AgentRunKind
import com.clma.app.data.model.isBot
import com.clma.app.data.agentrun.AgentRunRepository
import com.clma.app.data.agentrun.AgentRunStatus
import com.clma.app.data.ai.tools.HeadlessConversations
import com.clma.app.data.ai.AssistantResolver
import com.clma.app.data.ai.ToolSurfaceResolver
import com.clma.app.data.ai.tools.LocalTools
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.data.db.entity.ScheduledJobRunEntity
import com.clma.app.data.model.Conversation
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.repository.ScheduledJobRepository
import com.clma.app.data.repository.ScheduledJobRunRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

private const val TAG = "CronJobExecution"

/** Outer bound on how long after [startedAtMs] a WorkManager replay can plausibly arrive. */
internal const val REPLAY_WINDOW_MS = 10L * 60_000L

/**
 * Prepended to every cron LLM-mode prompt. Models otherwise treat a `post_notification`
 * call as "done" and leave a terse chat reply, but the reply IS what the user reads when
 * they tap that notification (it deep-links back to this conversation), so it has to
 * carry the full result, not the notification.
 */
private const val CRON_DELIVERY_DIRECTIVE = "[System] Your full text reply to this task is saved to a conversation the user can open in the app, including by tapping any notification you post (the notification deep-links to this conversation). ALWAYS write your complete result as your reply here. If you also call post_notification, keep the notification a short alert and still include the full content in your reply. Do not rely on writing files or external channels for the user to read the result: your reply in this conversation is the record."

/**
 * Wait for the ChatService generation job on [flow] to terminate (transition to null)
 * within a wall-clock [timeoutMs] cap. Returns `true` on natural completion, `false` if
 * the cap fired first.
 *
 * The `Unit` sentinel is load-bearing: `.first { it == null }` returns the matched value
 * (null), and `withTimeoutOrNull` also returns null on timeout. Without the sentinel the
 * two outcomes are indistinguishable — every successful LLM-mode cron run was
 * misclassified as `timed_out` until this fix. (SubAgentEngine carries the same fix
 * inline; this helper exists so a JVM unit test can pin the contract.)
 */
internal suspend fun awaitGenerationTerminal(
    flow: Flow<Job?>,
    timeoutMs: Long,
): Boolean {
    val completed: Unit? = withTimeoutOrNull(timeoutMs) {
        flow.first { it == null }
        Unit
    }
    return completed != null
}

/**
 * Turn an [awaitGenerationTerminal] result into the LLM-mode run outcome, stopping the
 * still-running generation on timeout via [stop]. Left uncalled, a timed-out generation
 * keeps burning tokens indefinitely, and a later fire of the same job can start a second
 * parallel generation while the first is still going. [stop] is responsible for its own
 * failure handling (see the call site in [CronJobExecution.runLlm]) — this function only
 * guarantees it is invoked before the timeout is reported. Split out (like
 * [awaitGenerationTerminal]) so a JVM test can pin the stop-on-timeout contract without a
 * live ChatService.
 */
internal suspend fun finishRunLlm(
    completed: Boolean,
    convId: Uuid,
    stop: suspend () -> Unit,
): Triple<String, String?, Uuid?> {
    if (!completed) {
        stop()
        return Triple("timed_out", "llm turn exceeded 15min", convId)
    }
    return Triple("success", null, convId)
}

/**
 * The slot to stamp into the run row. Manual fires (trigger_job_now) happen at nowMs and
 * are NOT bound to any scheduled slot — stamping them with [jobNextRunAtMs] would poison
 * the next regular fire's replay guard. Natural fires stamp the slot they were enqueued
 * for so a true WorkManager replay still matches. Prefer the immutable work input:
 * job.nextRunAtMs may already point at the following fire when this request is replayed.
 */
internal fun computeRunSlot(
    isManual: Boolean,
    jobNextRunAtMs: Long?,
    nowMs: Long,
    enqueuedSlotMs: Long? = null,
): Long = if (isManual) nowMs else (enqueuedSlotMs ?: jobNextRunAtMs ?: nowMs)

/**
 * A WorkManager replay re-fires the SAME enqueued work request, so a true replay's
 * [slotMs] matches the prior row's exactly AND its [nowMs] is within minutes of the prior
 * row's [ScheduledJobRunEntity.startedAtMs] for legacy work without a frozen slot.
 * An explicit slot remains the same even after a long process restart, so it must not
 * expire after ten minutes. The time window only protects legacy, DB-derived slots.
 */
internal fun shouldSuppressAsReplay(
    priorRow: ScheduledJobRunEntity?,
    slotMs: Long,
    nowMs: Long,
    windowMs: Long = REPLAY_WINDOW_MS,
    slotIsExplicit: Boolean = false,
): Boolean {
    if (priorRow == null) return false
    if (priorRow.scheduledAtMs != slotMs) return false
    if (priorRow.outcome == "concurrent_skip" || priorRow.outcome == "skipped_catchup") return false
    return slotIsExplicit || priorRow.startedAtMs >= nowMs - windowMs
}

/**
 * Ceiling on how many run-history rows a single job's max_runs can force [trim] to retain.
 * schedule_job only validates max_runs >= 1 (ScheduleJobValidator), so without this cap
 * historyRetentionFor scales with an unbounded max_runs and trim(keep=...) would retain the
 * job's run history essentially forever — the same class of unbounded-row-growth bug
 * [CatchupPlanner.SKIPPED_ROWS_CAP] bounds on the catchup side.
 */
internal const val MAX_HISTORY_RETENTION = 1000

/**
 * How many run-history rows [ScheduledJobRunDao.trim] must retain for max_runs enforcement
 * to stay correct. boundsExpired() derives the job's progress from
 * [ScheduledJobRunRepository.countSuccessful], which only sees rows that survived trim() —
 * trimming below [maxRuns] silently caps the achievable success count at the trim floor, so
 * a job configured for e.g. 150 runs would fire forever once history reaches 100 rows.
 */
internal fun historyRetentionFor(maxRuns: Int?, baseline: Int = 100): Int =
    maxOf(baseline, maxRuns ?: 0).coerceAtMost(MAX_HISTORY_RETENTION)

/**
 * Tracks active executions across the service and WorkManager in the app process. Prevents two
 * concurrent fires from racing on the same job — the second one writes a
 * 'concurrent_skip' history row and returns immediately.
 */
private object CronJobRunningTracker {
    private val running = ConcurrentHashMap.newKeySet<String>()
    fun isRunning(jobId: String): Boolean = jobId in running
    fun start(jobId: String): Boolean = running.add(jobId)
    fun stop(jobId: String) { running.remove(jobId) }
}

internal fun isCronJobRunning(jobId: String): Boolean = CronJobRunningTracker.isRunning(jobId)

internal suspend fun withCronMaintenanceClaim(jobId: String, block: suspend () -> Unit): Boolean {
    if (!CronJobRunningTracker.start(jobId)) return false
    try {
        block()
        return true
    } finally {
        CronJobRunningTracker.stop(jobId)
    }
}

internal class CronJobExecution(
    private val applicationContext: Context,
    private val fromWorker: Boolean,
) : KoinComponent {

    private val repo: ScheduledJobRepository by inject()
    private val runRepo: ScheduledJobRunRepository by inject()
    private val scheduler: CronJobScheduler by inject()
    private val chatService: ChatService by inject()
    private val conversationRepo: ConversationRepository by inject()
    private val settingsStore: SettingsStore by inject()
    private val localTools: LocalTools by inject()
    private val directRunner: DirectModeActionRunner by inject()
    private val agentRunRepo: AgentRunRepository by inject()

    suspend fun execute(inputData: Data): Result {
        // WorkManager may deliver old requests after an upgrade; they are retired.
        if (inputData.getString(KEY_RESUME_CONVERSATION) != null ||
            inputData.getString(KEY_EXPIRE_CONVERSATION) != null
        ) return Result.success()

        val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
        val isManual = inputData.getBoolean(KEY_MANUAL, false)
        val enqueuedSlotMs = inputData.keyValueMap[KEY_SCHEDULED_AT_MS] as? Long
        if (inputData.getString("bot_event_context") != null ||
            inputData.keyValueMap.containsKey("bot_queued_slot") ||
            inputData.getString("bot_quota_run") != null
        ) return Result.success()

        val deliveryJob = repo.getById(jobId) ?: return Result.success()
        if (isRetiredJob(deliveryJob)) return Result.success()
        val isCatchup = inputData.getBoolean(CronJobWorker.KEY_CATCHUP, false)
        val recoveryRevision = inputData.getString(CRON_RECOVERY_REVISION)
        val rearmRecovery = recoveryRevision == null || inputData.getBoolean(CRON_RECOVERY_FINAL, true)
        if (!CronJobRunningTracker.start(jobId)) {
            recordRun(jobId, scheduledAtMs = enqueuedSlotMs ?: System.currentTimeMillis(),
                outcome = "concurrent_skip", mode = "?", convId = null, errorMessage = null)
            return Result.success()
        }

        val nowMs = System.currentTimeMillis()
        val runRowId = Uuid.random().toString()

        try {
            val job = repo.getById(jobId) ?: return Result.success()
            if (!job.enabled || isRetiredJob(job)) return Result.success()
            if (recoveryRevision != null &&
                !acceptsCronRecovery(job, false, enqueuedSlotMs, recoveryRevision, nowMs)
            ) return Result.success()

            // Superseded alarms cannot run an ordinary slot already edited or advanced.
            val durableSlot = if (!isManual && !isCatchup) {
                regularCronDeliverySlot(job, enqueuedSlotMs, nowMs) ?: return Result.success()
            } else null

            // Bounds re-check (defends against a stale enqueue surviving a job edit).
            if (boundsExpired(job, nowMs)) {
                repo.updateIfSameScheduleType(job.copy(enabled = false))
                return Result.success()
            }

            val scheduledAtMs = computeRunSlot(isManual, job.nextRunAtMs, nowMs, enqueuedSlotMs ?: durableSlot)
            val regularFire = !isManual

            // Replay guard runs BEFORE the optimistic insert, else the insert self-matches.
            // Manual fires skip the guard so the user can always force a fresh fire.
            if (regularFire) {
                val priorRow = runRepo.getForSlot(jobId, scheduledAtMs)
                if (priorRow != null && shouldSuppressAsReplay(
                        priorRow, scheduledAtMs, nowMs, slotIsExplicit = enqueuedSlotMs != null || durableSlot != null,
                    )) {
                    Log.w(TAG, "doWork: suppressing likely WorkManager replay for $jobId " +
                            "(prior row ${priorRow.id} same scheduledAtMs=$scheduledAtMs outcome=${priorRow.outcome})")
                    if (priorRow.finishedAtMs == null) {
                        runRepo.update(priorRow.copy(
                            finishedAtMs = nowMs,
                            outcome = "process_killed_replay",
                            errorMessage = "worker terminated mid-execute",
                        ))
                    }
                    runRepo.insert(ScheduledJobRunEntity(
                        id = runRowId,
                        jobId = jobId,
                        mode = job.mode,
                        scheduledAtMs = scheduledAtMs,
                        startedAtMs = nowMs,
                        finishedAtMs = nowMs,
                        outcome = "process_killed_replay",
                        conversationId = null,
                        errorMessage = "duplicate fire suppressed (prior run ${priorRow.id})",
                    ))
                    // Recover a process death between executing the task and rearming it.
                    // If the cursor already advanced, leave that successor alone.
                    if (job.nextRunAtMs == scheduledAtMs && priorRow.outcome != "waiting_quota") {
                        val priorOutcome = if (priorRow.finishedAtMs == null) "process_killed_replay" else priorRow.outcome
                        advanceSchedule(job, priorRow.startedAtMs, priorOutcome, recovery = recoveryRevision != null,
                            rearm = rearmRecovery)
                    }
                    runRepo.trim(jobId, keep = historyRetentionFor(job.maxRuns))
                    return Result.success()
                }
            }

            // Persist the slot claim before any side effects, while still holding the job
            // tracker. The other delivery path either sees the tracker or this row.
            runRepo.insert(ScheduledJobRunEntity(
                id = runRowId,
                jobId = jobId,
                mode = job.mode,
                scheduledAtMs = scheduledAtMs,
                startedAtMs = nowMs,
                finishedAtMs = null,
                outcome = "success",                          // optimistic
                conversationId = null,
                errorMessage = null,
            ))

            // Phase 24 — open the cross-pillar ledger row alongside the domain detail row.
            // domain_id is keyed per-fire (jobId:slot) so a replay or a later fire of the
            // same job is a distinct ledger row. Best-effort: ledger failures never break the
            // cron run.
            val ledgerId = agentRunRepo.open(
                kind = AgentRunKind.Cron,
                domainId = "$jobId:$scheduledAtMs",
                metadata = buildJsonObject {
                    put("job_name", job.name)
                    put("mode", job.mode)
                    put("manual", isManual)
                },
            )

            val (outcome, errorMessage, convIdMaybe) = when {
                job.mode == "llm" -> runLlm(job)
                job.mode == "direct" -> runDirect(job)
                else -> Triple("failed", "unknown_mode:${job.mode}", null)
            }

            runRepo.update(ScheduledJobRunEntity(
                id = runRowId,
                jobId = jobId,
                mode = job.mode,
                scheduledAtMs = scheduledAtMs,
                startedAtMs = nowMs,
                finishedAtMs = System.currentTimeMillis(),
                outcome = outcome,
                conversationId = convIdMaybe?.toString(),
                errorMessage = errorMessage?.take(500),
            ))

            // Phase 24 — mirror the terminal outcome into the cross-pillar ledger. Cron
            // outcomes map to: success → succeeded; timed_out / failed / unknown → failed.
            // (concurrent_skip / skipped_catchup / process_killed_replay never reach here —
            // they early-return before the ledger row is opened.)
            agentRunRepo.markTerminal(
                id = ledgerId,
                status = if (outcome == "success") AgentRunStatus.succeeded else AgentRunStatus.failed,
                lastError = if (outcome == "success") null else "$outcome: ${errorMessage.orEmpty()}",
            )
            if (outcome != "success" && outcome != "skipped") {
                postFailureNotification(job.id, job.name, "$outcome: ${errorMessage.orEmpty()}", convIdMaybe)
            }

            // Manual fires (trigger_job_now) are bonus — they get a history row but
            // don't bump runs_so_far or lastRunAtMs (per spec Decision 13). The regular
            // schedule continues unaffected.
            if (!isManual) {
                advanceSchedule(job, nowMs, outcome, recovery = recoveryRevision != null, rearm = rearmRecovery)
            }

            // Trim history at the end so this row's insert/update is reflected in the cap.
            runRepo.trim(jobId, keep = historyRetentionFor(job.maxRuns))

            return Result.success()
        } finally {
            CronJobRunningTracker.stop(jobId)
        }
    }

    private suspend fun advanceSchedule(
        job: ScheduledJobEntity, startedAtMs: Long, outcome: String,
        recovery: Boolean = false, rearm: Boolean = true,
    ) {
        val runsSoFar = if (outcome == "success") runRepo.countSuccessful(job.id) else job.runsSoFar
        val maxReached = job.maxRuns != null && runsSoFar >= job.maxRuns
        val updated = job.copy(
            lastRunAtMs = startedAtMs,
            runsSoFar = runsSoFar,
            enabled = job.enabled && job.scheduleType != "once" && !maxReached,
        )
        val persisted = if (recovery) repo.updateIfUnchanged(job, updated) else repo.updateIfSameScheduleType(updated)
        if (persisted && updated.enabled && rearm) scheduler.schedule(updated, fromWorker = fromWorker, recovery = recovery)
    }

    /** Only completed successes consume max_runs; an optimistic in-flight row does not. */
    private suspend fun boundsExpired(job: ScheduledJobEntity, nowMs: Long): Boolean {
        if (job.endAtUnixMs != null && nowMs > job.endAtUnixMs) return true
        if (job.maxRuns != null) {
            val successCount = runRepo.countSuccessful(job.id)
            if (successCount >= job.maxRuns) return true
        }
        return false
    }

    private suspend fun runLlm(job: ScheduledJobEntity): Triple<String, String?, Uuid?> {
        val prompt = job.prompt ?: return Triple("failed", "missing_prompt_for_llm_mode", null)
        val assistantUuid = runCatching { Uuid.parse(job.assistantId) }.getOrNull()
            ?: return Triple("failed", "bad_assistant_id:${job.assistantId}", null)

        val modelId = job.modelId
        val model = modelId?.let { settingsStore.settingsFlow.first().scheduledJobModel(it) }
        if (modelId != null && model == null) {
            return Triple("failed", applicationContext.getString(com.clma.app.R.string.scheduled_job_model_unavailable), null)
        }
        val conv = Conversation.ofId(
            id = Uuid.random(),
            assistantId = assistantUuid,
            newConversation = true,
        ).copy(title = "[Scheduled] ${job.name}", chatModelId = model?.id)
        conversationRepo.insertConversation(conv)
        chatService.initializeConversation(conv.id, selectAssistant = false)
        HeadlessConversations.mark(conv.id)
        if (modelId != null) ScheduledJobModelPins.add(conv.id, modelId)
        try {
            val task = buildString {
                append(CRON_DELIVERY_DIRECTIVE)
                append("\n\n")
                append(prompt)
            }
            chatService.sendMessage(conv.id, listOf(UIMessagePart.Text(task)))
            // Wait for the generation job to clear, with a 15-min wall-clock cap.
            // See awaitGenerationTerminal's KDoc for the Unit-sentinel rationale.
            val completed = awaitGenerationTerminal(
                flow = chatService.getGenerationJobStateFlow(conv.id),
                timeoutMs = 15L * 60_000L,
            )
            if (completed && modelId != null) {
                chatService.errors.value.lastOrNull { it.conversationId == conv.id }?.let {
                    return Triple("failed", it.error.message, conv.id)
                }
            }
            return finishRunLlm(completed, conv.id) {
                runCatching { chatService.stopGeneration(conv.id) }
                    .onFailure { Log.w(TAG, "runLlm: stopGeneration failed after timeout for ${job.id}", it) }
            }
        } catch (t: Throwable) {
            return Triple("failed", "${t::class.simpleName}: ${t.message.orEmpty()}", conv.id)
        } finally {
            ScheduledJobModelPins.remove(conv.id)
            HeadlessConversations.unmark(conv.id)
        }
    }

    private suspend fun runDirect(job: ScheduledJobEntity): Triple<String, String?, Uuid?> {
        // Replay idempotency guard: if WorkManager replays this worker after a process kill,
        // a run row for this job will already exist with a very recent startedAtMs.
        // Treat any non-skip row created within the last 5 minutes as a duplicate and bail.
        val actionsJson = job.actionsJson ?: return Triple("failed", "missing_actions_for_direct_mode", null)
        val parsed = DirectModeActionRunner.parse(actionsJson).getOrElse {
            return Triple("failed", "actions_parse:${(it as? DirectModeActionRunner.ParseError)?.code ?: it.message}", null)
        }
        // Tool list scoped to the job's assistant — same path ChatService uses.
        val assistantUuid = runCatching { Uuid.parse(job.assistantId) }.getOrNull()
            ?: return Triple("failed", "bad_assistant_id:${job.assistantId}", null)
        val settings = settingsStore.settingsFlow.first()
        val assistant = AssistantResolver.byId(settings, assistantUuid)
            ?: return Triple("failed", "assistant_not_found", null)
        // Headless context — sub-agent recursion guard fires from this dispatch path so
        // a cron job's direct-mode action sequence cannot itself spawn a sub-agent.
        val tools = ToolSurfaceResolver.resolve(
            localTools = localTools,
            assistant = assistant,
            context = ToolSurfaceResolver.headlessContext(assistantUuid),
        )
        val seq = directRunner.run(parsed, tools)
        return Triple(seq.finalOutcome, seq.errorMessage, null)
    }

    private suspend fun isRetiredJob(job: ScheduledJobEntity): Boolean {
        if (job.scheduleType == RETIRED_EVENT_SCHEDULE_TYPE) return true
        val id = runCatching { Uuid.parse(job.assistantId) }.getOrNull() ?: return false
        val settings = settingsStore.settingsFlow.first { !it.init }
        return AssistantResolver.byId(settings, id)?.isBot == true
    }

    private suspend fun recordRun(
        jobId: String,
        scheduledAtMs: Long,
        outcome: String,
        mode: String,
        convId: Uuid?,
        errorMessage: String?,
    ) {
        // Used for the concurrent_skip early return only. execute() is already a suspend
        // function on the worker's dispatcher, so this insert runs inline. No runBlocking
        // bridge needed (which would have blocked the worker thread).
        runCatching {
            runRepo.insert(ScheduledJobRunEntity(
                id = Uuid.random().toString(),
                jobId = jobId,
                mode = mode,
                scheduledAtMs = scheduledAtMs,
                startedAtMs = scheduledAtMs,
                finishedAtMs = scheduledAtMs,
                outcome = outcome,
                conversationId = convId?.toString(),
                errorMessage = errorMessage?.take(500),
            ))
        }.onFailure { Log.w(TAG, "recordRun failed", it) }
    }

    private fun postFailureNotification(
        jobId: String,
        jobName: String,
        errorMessage: String,
        conversationId: Uuid?,
    ) {
        val ctx = applicationContext
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, "Scheduled jobs", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val detail = "$jobName: $errorMessage"
        val builder = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setContentTitle("Scheduled job failed")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setAutoCancel(true)
        if (conversationId != null) {
            val intent = Intent(ctx, RouteActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                data = Uri.parse("clma://cron/$conversationId")
                putExtra("conversationId", conversationId.toString())
            }
            builder.setContentIntent(PendingIntent.getActivity(
                ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE,
            ))
        }
        try {
            // jobId is the job's DB primary key (a stable UUID string), not the
            // user-editable display name — two jobs can share a name (and thus a
            // hashCode) but never an id, so this can't collide across different jobs
            // while still hashing to the same value across reruns of the same job.
            NotificationManagerCompat.from(ctx).notify(jobId.hashCode(), builder.build())
        } catch (_: SecurityException) { /* POST_NOTIFICATIONS not granted — fine */ }
    }
}
