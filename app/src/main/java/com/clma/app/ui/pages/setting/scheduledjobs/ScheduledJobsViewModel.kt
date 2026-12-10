package com.clma.app.ui.pages.setting.scheduledjobs

import com.clma.app.data.db.entity.RETIRED_EVENT_SCHEDULE_TYPE
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import com.clma.app.data.db.entity.ScheduledJobEntity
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
            repository.update(updated)
            if (enabled) scheduler.schedule(updated) else scheduler.cancel(id)
        }
    }

    fun delete(id: String, onDone: () -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            get(id) ?: return@launch
            scheduler.cancel(id)
            runRepository.deleteAllForJob(id)
            repository.deleteById(id)
            // Callers pass UI work (nav.popBackStack) — must not run on the IO dispatcher.
            withContext(Dispatchers.Main) { onDone() }
        }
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
