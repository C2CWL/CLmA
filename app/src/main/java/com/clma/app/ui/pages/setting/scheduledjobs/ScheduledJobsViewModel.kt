package com.clma.app.ui.pages.setting.scheduledjobs

import com.clma.app.data.db.entity.RETIRED_EVENT_SCHEDULE_TYPE
import androidx.lifecycle.ViewModel
import com.clma.app.data.ai.scheduledJobModel
import com.clma.app.data.assistant.classicAssistants
import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.data.datastore.Settings
import kotlin.uuid.Uuid
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import com.clma.app.data.assistant.libraryScope
import com.clma.app.data.assistant.activeLibraryIsBot
import com.clma.app.data.datastore.SettingsStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.clma.app.data.db.entity.ScheduledJobRunEntity
import com.clma.app.data.repository.ScheduledJobRepository
import com.clma.app.data.repository.ScheduledJobRunRepository
import com.clma.app.service.CronJobScheduler

/**
 * Backs the Settings → Scheduled Jobs list + detail screens. Mirrors the responsibilities
 * the cron-job *tools* expose to the LLM (`list_jobs`, `pause_job`, `resume_job`,
 * `trigger_job_now`, `delete_job`, `get_job_history`) so the UI can drive every operation
 * the assistant can — without going through the LLM.
 *
 * State changes go through [ScheduledJobRepository] AND [CronJobScheduler] in the same
 * order the tools use, so the WorkManager schedule and the DB row stay in lock-step.
 */
class ScheduledJobsViewModel(
    private val repository: ScheduledJobRepository,
    private val runRepository: ScheduledJobRunRepository,
    private val scheduler: CronJobScheduler,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    val jobs: StateFlow<List<ScheduledJobEntity>> =
        combine(repository.observeAll(), settingsStore.settingsFlow) { jobs, settings ->
            if (settings.activeLibraryIsBot()) return@combine emptyList()
            val scope = settings.libraryScope(bot = false)
            jobs.filter { it.scheduleType != RETIRED_EVENT_SCHEDULE_TYPE && scope.allows(it.assistantId) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val job = get(id) ?: return@launch
            val updated = job.copy(enabled = enabled)
            if (!repository.setEnabled(id, enabled)) return@launch
            if (enabled) scheduler.schedule(updated) else scheduler.cancel(id)
        }
    }

    internal suspend fun create(draft: ScheduledJobDraft): Boolean = withContext(Dispatchers.IO) {
        val settings = settingsStore.settingsFlow.value
        if (settings.activeLibraryIsBot()) return@withContext false
        val assistant = settings.scheduledJobAssistant() ?: return@withContext false
        val now = System.currentTimeMillis()
        val timing = draft.timing(now) ?: return@withContext false
        if (draft.name.trim().isEmpty() || draft.name.length > 80 ||
            draft.prompt.isBlank() || draft.prompt.length > 4000 ||
            (draft.modelId != null && settings.scheduledJobModel(draft.modelId) == null)
        ) return@withContext false
        val job = ScheduledJobEntity(
            id = Uuid.random().toString(),
            name = draft.name.trim(),
            prompt = draft.prompt.trim(),
            assistantId = assistant.id.toString(),
            scheduleType = if (draft.daily) "cron" else "once",
            atUnixMs = timing.atUnixMs,
            cronExpression = timing.cronExpression,
            createdAtMs = now,
            modelId = draft.modelId,
        )
        repository.upsert(job)
        // Once persisted, the scheduler's recovery can also arm this job after interruption.
        scheduler.schedule(job)
        true
    }

    suspend fun replaceModel(id: String, modelId: String?): Boolean = withContext(Dispatchers.IO) {
        val job = get(id) ?: return@withContext false
        if (job.mode != "llm" ||
            (modelId != null && settingsStore.settingsFlow.value.scheduledJobModel(modelId) == null)
        ) return@withContext false
        // Do not replace scheduled deliveries, reset counters or touch completed runs.
        repository.setModel(job.id, modelId)
    }

    fun delete(id: String, onDone: () -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            get(id) ?: return@launch
            remove(id)
            // Callers pass UI work (nav.popBackStack) — must not run on the IO dispatcher.
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    internal fun deleteSelected(confirmedIds: Set<String>, onDone: (Set<String>) -> Unit) {
        // The dialog passes a fixed snapshot, never a live query. Validate each job again
        // since it can disappear or leave the current assistant library before execution.
        val snapshot = confirmedIds.toSet()
        viewModelScope.launch {
            val failures = withContext(Dispatchers.IO) {
                snapshot.filterTo(mutableSetOf()) { id ->
                    try {
                        if (get(id) != null) remove(id)
                        false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        true
                    }
                }
            }
            onDone(failures)
        }
    }

    private suspend fun remove(id: String) {
        scheduler.cancel(id)
        runRepository.deleteAllForJob(id)
        repository.deleteById(id)
    }

    /** Manually fire — same path as the LLM's trigger_job_now tool. */
    suspend fun runNow(id: String): RunNowOutcome {
        val job = get(id) ?: return RunNowOutcome.NotFound
        if (!job.enabled) return RunNowOutcome.Disabled
        scheduler.triggerNow(id)
        return RunNowOutcome.Fired
    }

    suspend fun history(id: String, limit: Int = 20): List<ScheduledJobRunEntity> =
        if (get(id) == null) emptyList() else runRepository.getRecent(id, limit)

    suspend fun get(id: String): ScheduledJobEntity? = repository.getById(id)?.takeIf {
        val settings = settingsStore.settingsFlow.value
        it.scheduleType != RETIRED_EVENT_SCHEDULE_TYPE &&
            !settings.activeLibraryIsBot() && settings.libraryScope(bot = false).allows(it.assistantId)
    }

    enum class RunNowOutcome { Fired, NotFound, Disabled }
}

internal fun Settings.scheduledJobAssistant() =
    classicAssistants().let { assistants ->
        assistants.firstOrNull { it.id == assistantId } ?: assistants.firstOrNull()
    }
