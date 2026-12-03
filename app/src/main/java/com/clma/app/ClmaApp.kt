package com.clma.app

import com.clma.app.data.network.applyAppProxy
import com.clma.app.data.network.toProxyOrNull
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import com.clma.app.diagnostics.FunctionalDiagnostics
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.runtime.Composer
import androidx.compose.runtime.tooling.ComposeStackTraceMode
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Configuration
import androidx.work.DelegatingWorkerFactory
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.clma.app.data.files.FileFolders
import java.io.File
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.clma.common.android.LogLevel
import com.clma.common.android.Logging
import com.clma.ai.provider.providers.openai.PromptCacheDiagnostics
import com.clma.common.android.appTempFolder
import com.whl.quickjs.android.QuickJSLoader
import com.clma.app.di.appModule
import com.clma.app.di.dataSourceModule
import com.clma.app.di.repositoryModule
import com.clma.app.di.viewModelModule
import com.clma.app.data.files.FilesManager
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.ai.tools.HeadlessConversations
import com.clma.app.data.ai.tools.local.AccessibilityServiceHandle
import com.clma.app.data.sync.BackupManager
import com.clma.app.data.sync.RestoreFailedException
import com.clma.app.utils.JsonInstant
import com.clma.app.service.FloatingBallService
import com.clma.app.service.LegacyWorkerFactory
import com.clma.app.service.WebServerService
import com.clma.app.utils.CrashHandler
import com.clma.app.utils.DatabaseUtil
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.workspace.WorkspaceManager
import com.clma.app.ui.hooks.readBooleanPreference
import com.clma.app.ui.hooks.writeBooleanPreference
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.androidx.workmanager.factory.KoinWorkerFactory
import org.koin.core.context.startKoin

private const val TAG = "ClmaApp"

const val BOT_WAIT_NOTIFICATION_CHANNEL_ID = "bot_condition_waits"
const val CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID = "chat_completed"
const val CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID = "chat_live_update"
const val WEB_SERVER_NOTIFICATION_CHANNEL_ID = "web_server"
const val FLOATING_BALL_NOTIFICATION_CHANNEL_ID = "floating_ball"

/** Set once the removed floating ball's picked-icon files have been deleted from filesDir. */
private const val LEGACY_BALL_ICONS_CLEANED_KEY = "edge_bar_legacy_ball_icons_cleaned"

class ClmaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Give the accessibility tool bridge an application context so its "service not active"
        // envelope can tell "never enabled" apart from "the system killed it in the background".
        AccessibilityServiceHandle.attach(this)
        // Restore files and settings before eager Koin singletons or workers can access them.
        try {
            val restored = runBlocking(Dispatchers.IO) {
                BackupManager.applyPendingRestore(this@ClmaApp, JsonInstant)
            }
            if (restored) {
                Toast.makeText(this, R.string.backup_page_restore_success, Toast.LENGTH_LONG).show()
            }
        } catch (e: RestoreFailedException) {
            Log.e(TAG, "Backup restore rolled back", e)
            Toast.makeText(this, "备份恢复失败，已保留原数据。请重新导入备份。", Toast.LENGTH_LONG).show()
        }

        // :ai (and other sub-:app modules) have no BuildConfig of their own, so this is
        // how their provider code learns whether it's running a debug build — needed to
        // gate full request/response body logging the same way HttpLoggingInterceptor
        // is already gated behind BuildConfig.DEBUG in DataSourceModule.
        Logging.setDebugLoggingEnabled(BuildConfig.DEBUG)
        // Rolling on-disk log so a crash or a failed request is still diagnosable after the
        // process (and the in-memory ring buffer) is gone.
        Logging.init(
            dir = java.io.File(filesDir, "logs"),
            minLevel = if (BuildConfig.DEBUG) LogLevel.DEBUG else LogLevel.INFO,
        )
        // Recover native exits before workers and eager services can start local inference.
        CrashHandler.install(this)
        FunctionalDiagnostics.init(this)
        startKoin {
            androidLogger()
            androidContext(this@ClmaApp)
            modules(appModule, viewModelModule, dataSourceModule, repositoryModule)
        }
        installProxyAwareNetworkClients()
        observeLocalSnapshots()
        initWorkManager()
        get<AppScope>().launch(Dispatchers.IO) {
            com.clma.app.data.botmode.memory.BotMemoryWorker.observeBots(this@ClmaApp, get<SettingsStore>())
        }
        // Retire the periodic probe persisted by older builds.
        WorkManager.getInstance(this).cancelUniqueWork("telegram_bot_health")
        this.createNotificationChannel()
        com.clma.app.data.ai.tools.local.VirtualDisplayController.initialize(this)
        com.clma.app.service.VirtualDisplayNotifications.observe(this, get<AppScope>())

        // Restore the Logs screen logging switches from settings (and keep them in sync):
        // Logging and PromptCacheDiagnostics have no access to the DataStore, so the
        // persisted values are pushed into them here. settingsFlowRaw (not settingsFlow)
        // so the dummy pre-load snapshot is never applied.
        restoreLoggingSettings()

        // Restore any headless conversation IDs that survived a process kill; must run
        // before any cron worker fires so mark/unmark are consistent.
        HeadlessConversations.init(this)
        get<AppScope>().launch(Dispatchers.IO) {
            try {
                com.clma.app.data.botmode.board.BotBoardWorker.observe(this@ClmaApp)
            } catch (error: java.io.IOException) {
                Log.w(TAG, "Could not observe local board", error)
            } catch (error: kotlinx.serialization.SerializationException) {
                Log.w(TAG, "Could not read local board", error)
            }
        }
        // Bot routine runs parked on an approval card (they outlive the worker that parked them).
        com.clma.app.data.botmode.BotRoutineApprovals.init(this)
        com.clma.app.service.BotThreadCleanupWorker.schedule(this)
        get<AppScope>().launch(Dispatchers.IO) {
            com.clma.app.service.BotDailyBriefWorker.observeSchedule(this@ClmaApp)
        }

        // Sweep orphan headless conversations created by workers that were killed mid-execute.
        sweepOrphanHeadlessConversations()

        // set cursor window size to 32MB
        DatabaseUtil.setCursorWindowSize(32 * 1024 * 1024)

        // Init QuickJS native library
        QuickJSLoader.init()

        // delete temp files
        deleteTempFiles()

        // cleanup stale tool output files
        cleanupToolOutputs()

        // cleanup workspace temp dirs (proot + rootfs /tmp)
        cleanupWorkspaceTempDirs()

        // check workspace integrity (mark workspaces with missing files as broken after backup restore)
        checkWorkspaceIntegrity()

        // sync upload files to DB
        syncManagedFiles()

        // Start WebServer if enabled in settings
        startWebServerIfEnabled()

        // Bring the edge bar back if it was left on
        restoreFloatingBallIfEnabled()

        // ChatService registers lifecycle observers and must be constructed on main.
        eagerlyInitChatService()
        get<com.clma.app.data.botmode.local.BotLocalRuntime>()

        // Initialise the agent's `~` workspace at /data/data/<pkg>/files/workspace/.
        // Tools resolve `~` and `~/foo` paths to this dir, giving the LLM a stable
        // sandbox for `.learnings/`, scratch files, and skill state without scoped-
        // storage friction. Termux-style: private, persistent, OS-blessed.
        com.clma.app.data.ai.tools.local.AgentWorkspace.init(this)

        // TermuxPreferences is already constructed transitively via eagerlyInitChatService()
        // above (ChatService -> LocalTools -> TermuxPreferences), which runs its init{}
        // restore + persister wiring for TermuxIntegration.lastVerifiedOkAtMs (GitHub #14).
        // This explicit touch is a decoupled safety net so that persistence still initializes
        // if that construction chain is later refactored or throws before reaching
        // termuxPreferences.
        eagerlyInitTermuxPreferences()

        // Copy any default skills bundled in assets/default-skills/* into the user's skills
        // dir on first launch. SkillManager guards via a per-skill .seeded sentinel so this
        // is a one-time install — user edits / deletes are respected on subsequent launches.
        seedDefaultSkillsIfNeeded()

        // Increment launch count
        incrementLaunchCount()

        // Phase 12: kick off the workflow trigger registry. It subscribes to the workflows
        // table and reconciles broadcast receivers / time_cron schedules with
        // every change. With zero enabled workflows, no receivers are registered.
        startWorkflowRegistry()
        com.clma.app.service.BotRoutineEvents.start(this)

        // Phase-17 stability — register a network-change monitor that evicts OkHttp's
        // connection pool on every default-network transition. Fixes the post-Termux-
        // interactive-session "Unable to resolve host …" bug: when the user opens
        // Termux's terminal for `htop` the app backgrounds, Android may flip the
        // network into a restricted state, and the JVM's negative DNS cache plus
        // OkHttp's idle sockets keep the failure sticky after return. Eviction on the
        // next onAvailable forces a fresh DNS lookup + new socket on the next request.
        startNetworkChangeMonitor()

        // Phase 24 — unified AgentRun ledger boot recovery. Walk the ledger once per
        // process start: any autonomous run (cron / workflow / sub-agent / Telegram /
        // external automation) left in flight by a killed process is flipped to
        // `process_lost` and a single aggregate notification is fired. This is the
        // cross-pillar generalisation of the Phase 9.5 cron stranded-row sweep and is what
        // makes background sub-agents survivable across process death.
        runAgentRunBootRecovery()

        // Close reasoning parts a dead process left open. A stream killed mid-flight (process
        // reclaimed in the background, an install, a crash) persists its partial message with the
        // reasoning part still open, and the chat then renders "thinking for N seconds" on that
        // turn forever - the number keeps climbing. See OrphanedReasoningRecovery.
        runOrphanedReasoningRecovery()


        // Composer.setDiagnosticStackTraceMode(ComposeStackTraceMode.Auto)
    }

    private fun observeLocalSnapshots() {
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : androidx.lifecycle.DefaultLifecycleObserver {
                private var check: kotlinx.coroutines.Job? = null

                override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                    check = get<AppScope>().launch {
                        delay(15_000)
                        get<com.clma.app.data.sync.LocalSnapshotManager>().checkDue()
                    }
                }

                override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
                    check?.cancel()
                    check = null
                }
            }
        )
    }

    private fun restoreLoggingSettings() {
        get<AppScope>().launch(Dispatchers.IO) {
            get<SettingsStore>().settingsFlowRaw
                .map { it.recordRequests to it.promptCacheDiagnostics }
                .distinctUntilChanged()
                .catch { e -> Log.w(TAG, "Failed to restore logging settings", e) }
                .collect { (recordRequests, promptCacheDiagnostics) ->
                    Logging.setRequestLoggingEnabled(recordRequests)
                    PromptCacheDiagnostics.setEnabled(promptCacheDiagnostics)
                }
        }
    }

    /**
     * Phase 24 — run the unified AgentRun ledger boot-recovery sweep once per process
     * start. Best-effort: a slow or failed sweep must never block app start, so it runs on
     * the IO dispatcher off [AppScope] and swallows its own failures.
     */
    private fun runAgentRunBootRecovery() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<com.clma.app.data.agentrun.AgentRunBootRecovery>().runRecovery()
            }.onFailure {
                Log.w(TAG, "runAgentRunBootRecovery failed", it)
            }
        }
    }

    /**
     * Close reasoning parts left open by a process that died mid-stream, so a dead turn stops being
     * rendered as "still thinking". Best-effort, on IO, off [AppScope], failures swallowed - the
     * same contract as [runAgentRunBootRecovery].
     */
    private fun runOrphanedReasoningRecovery() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<com.clma.app.data.ai.OrphanedReasoningRecovery>().runRecovery()
            }.onFailure {
                Log.w(TAG, "runOrphanedReasoningRecovery failed", it)
            }
        }
    }

    private fun startWorkflowRegistry() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                val registry = get<com.clma.app.workflow.trigger.TriggerRegistry>()
                val engine = get<com.clma.app.workflow.execution.WorkflowEngine>()
                registry.setEngineCallback(engine.triggerCallback)
                registry.start()
            }.onFailure {
                Log.e(TAG, "startWorkflowRegistry failed", it)
            }
        }
    }

    /**
     * Modules below :app (:ai, :speech, :workspace) cannot read the network setting, so they
     * expose a hook the app process fills in at startup. Without this, remote attachments,
     * TTS synthesis and rootfs downloads opened their own direct connections and silently
     * ignored a configured app proxy.
     */
    private fun installProxyAwareNetworkClients() {
        runCatching {
            val settingsStore: SettingsStore = get()
            val sharedClient = OkHttpClient.Builder()
                .applyAppProxy(settingsStore)
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.MINUTES)
                .writeTimeout(120, TimeUnit.SECONDS)
                .build()
            com.clma.ai.util.AppNetwork.client = sharedClient
            com.clma.tts.net.SpeechHttp.base = sharedClient
            com.clma.workspace.WorkspaceDownloads.proxyFor = { url ->
                settingsStore.settingsFlow.value.networkSetting.proxyUrl.toProxyOrNull()
                    ?: runCatching {
                        val uri = url.toURI()
                        java.net.ProxySelector.getDefault()
                            ?.select(uri)
                            ?.firstOrNull { it.type() != java.net.Proxy.Type.DIRECT }
                    }.getOrNull()
            }
        }.onFailure { Log.w(TAG, "installProxyAwareNetworkClients failed", it) }
    }

    private fun startNetworkChangeMonitor() {
        runCatching {
            val client = get<okhttp3.OkHttpClient>()
            com.clma.app.utils.NetworkChangeMonitor.start(this, client)
        }.onFailure {
            Log.w(TAG, "startNetworkChangeMonitor failed", it)
        }
    }

    /**
     * Cleans up orphan conversations left by cron workers that were killed mid-execute.
     *
     * When a worker is killed between HeadlessConversations.mark() and unmark(), the
     * conversation ID remains in SharedPreferences. On the next app start we detect these
     * IDs and delete the corresponding "[Scheduled]" conversations from the DB so they
     * don't pollute the chat list.
     *
     * We clear the persisted set at the end regardless — if a conversation doesn't exist in
     * DB there's nothing to clean up, and stale IDs only confuse future sweeps.
     */
    /**
     * A Bot routine whose resume was running when the process died: its turn cannot be picked
     * up safely (a tool may have half-run), so the run is closed as interrupted instead.
     */
    private suspend fun settleInterruptedRoutineResumes() {
        val approvals = com.clma.app.data.botmode.BotRoutineApprovals
        val stuck = approvals.parked.value.filter { it.resuming }
        if (stuck.isEmpty()) return
        val runRepo = get<com.clma.app.data.repository.ScheduledJobRunRepository>()
        for (run in stuck) {
            runCatching {
                runRepo.update(
                    com.clma.app.data.db.entity.ScheduledJobRunEntity(
                        id = run.runId,
                        jobId = run.jobId,
                        mode = run.mode,
                        scheduledAtMs = run.scheduledAtMs,
                        startedAtMs = run.startedAtMs,
                        finishedAtMs = System.currentTimeMillis(),
                        outcome = "process_killed_replay",
                        conversationId = run.conversationId,
                        errorMessage = "interrupted while resuming after approval",
                    )
                )
            }.onFailure { Log.w(TAG, "settleInterruptedRoutineResumes: ${run.runId}", it) }
            approvals.remove(run.conversationId)
        }
    }

    private fun sweepOrphanHeadlessConversations() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                // A parked Bot routine conversation is the user's pending work, never an orphan
                // (read before settling, so an interrupted resume keeps its conversation too).
                val parked = com.clma.app.data.botmode.BotRoutineApprovals.conversationIds()
                settleInterruptedRoutineResumes()
                val orphanIds = HeadlessConversations.activeIds().filterNot { it.toString() in parked }
                if (orphanIds.isEmpty()) {
                    HeadlessConversations.clearAll()
                    return@runCatching
                }
                Log.i(TAG, "sweepOrphanHeadlessConversations: found ${orphanIds.size} candidate(s)")
                val convRepo = get<com.clma.app.data.repository.ConversationRepository>()
                for (id in orphanIds) {
                    runCatching {
                        val conv = convRepo.getConversationById(id)
                        if (conv != null && conv.title.startsWith("[Scheduled]")) {
                            Log.i(TAG, "sweepOrphanHeadlessConversations: deleting orphan conv $id")
                            convRepo.deleteConversation(conv)
                        }
                    }.onFailure { Log.w(TAG, "sweepOrphanHeadlessConversations: error for $id", it) }
                }
                HeadlessConversations.clearAll()
                Log.i(TAG, "sweepOrphanHeadlessConversations: sweep complete")
            }.onFailure {
                Log.e(TAG, "sweepOrphanHeadlessConversations failed", it)
            }
        }
    }

    private fun incrementLaunchCount() {
        get<AppScope>().launch {
            runCatching {
                val count = get<SettingsStore>().incrementLaunchCount()
                Log.i(TAG, "incrementLaunchCount: $count")
            }.onFailure {
                Log.e(TAG, "incrementLaunchCount failed", it)
            }
        }
    }

    private fun eagerlyInitChatService() {
        try {
            // Just resolving the singleton triggers Koin's factory; the side effect we care
            // about is the LifecycleRegistry.addObserver call inside ChatService.<init>,
            // which Android requires to happen on the main thread.
            get<com.clma.app.service.ChatService>()
        } catch (t: Throwable) {
            Log.e(TAG, "eagerlyInitChatService failed", t)
        }
    }

    // Decoupled safety net: normally a no-op since eagerlyInitChatService() already
    // constructed TermuxPreferences transitively; kept independent in case that chain changes.
    private fun eagerlyInitTermuxPreferences() {
        try {
            get<com.clma.app.data.preferences.TermuxPreferences>()
        } catch (t: Throwable) {
            Log.e(TAG, "eagerlyInitTermuxPreferences failed", t)
        }
    }

    /**
     * Same setup Koin's `workManagerFactory()` does (the manifest removes the default
     * WorkManagerInitializer), plus [LegacyWorkerFactory] so work enqueued before the
     * me.rerere.rikkahub -> com.clma.app package move — persisted with the old worker class
     * names — still resolves to the moved workers instead of failing with
     * ClassNotFoundException.
     */
    private fun initWorkManager() {
        if (WorkManager.isInitialized()) return
        val factory = DelegatingWorkerFactory().apply {
            addFactory(KoinWorkerFactory())
            addFactory(LegacyWorkerFactory())
        }
        WorkManager.initialize(
            this,
            Configuration.Builder().setWorkerFactory(factory).build(),
        )
    }

    private fun cleanupWorkspaceTempDirs() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<WorkspaceManager>().cleanupAllTempDirs()
            }.onFailure {
                Log.e(TAG, "cleanupWorkspaceTempDirs failed", it)
            }
        }
    }

    private fun seedDefaultSkillsIfNeeded() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<com.clma.app.data.files.SkillManager>().seedDefaultSkillsIfNeeded()
            }.onFailure {
                Log.e(TAG, "seedDefaultSkillsIfNeeded failed", it)
            }
        }
    }

    private fun checkWorkspaceIntegrity() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<WorkspaceRepository>().checkIntegrity()
            }.onFailure {
                Log.e(TAG, "checkWorkspaceIntegrity failed", it)
            }
        }
    }

    private fun deleteTempFiles() {
        get<AppScope>().launch(Dispatchers.IO) {
            val dir = appTempFolder
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
    }

    private fun cleanupToolOutputs() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                val dir = File(filesDir, FileFolders.TOOL_OUTPUTS)
                if (dir.exists()) {
                    dir.deleteRecursively()
                }
            }
        }
    }

    private fun syncManagedFiles() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<FilesManager>().syncFolder()
            }.onFailure {
                Log.e(TAG, "syncManagedFiles failed", it)
            }
        }
    }

    /**
     * Bring the edge bar (formerly the floating ball) back after a process start when it is still
     * enabled. The service is
     * START_NOT_STICKY (so turning it off is final), which means the OS will not revive it on its
     * own — we restore it here.
     *
     * Skipped when SYSTEM_ALERT_WINDOW is missing: FloatingBallService would immediately stop
     * itself anyway, and we avoid leaving a useless foreground service behind.
     */
    private fun restoreFloatingBallIfEnabled() {
        get<AppScope>().launch(Dispatchers.IO) {
            // One-time cleanup: the removed floating ball could show a user-picked picture, copied
            // into filesDir as floating_ball_icon*. Nothing reads those any more.
            runCatching {
                if (!readBooleanPreference(LEGACY_BALL_ICONS_CLEANED_KEY)) {
                    filesDir.listFiles { file -> file.isFile && file.name.startsWith("floating_ball_icon") }
                        ?.forEach { it.delete() }
                    writeBooleanPreference(LEGACY_BALL_ICONS_CLEANED_KEY, true)
                }
            }.onFailure {
                Log.w(TAG, "legacy floating-ball icon cleanup failed", it)
            }
            runCatching {
                val settings = get<SettingsStore>().settingsFlowRaw.first()
                if (!settings.floatingBallEnabled) return@runCatching
                if (!Settings.canDrawOverlays(this@ClmaApp)) {
                    Log.w(TAG, "restoreFloatingBallIfEnabled: overlay permission not granted, skipping")
                    return@runCatching
                }
                FloatingBallService.start(this@ClmaApp)
            }.onFailure {
                Log.e(TAG, "restoreFloatingBallIfEnabled failed", it)
            }
        }
    }

    private fun startWebServerIfEnabled() {
        get<AppScope>().launch {
            runCatching {
                delay(500)
                val settings = get<SettingsStore>().settingsFlowRaw.first()
                if (settings.webServerEnabled) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            this@ClmaApp,
                            android.Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        Log.w(TAG, "startWebServerIfEnabled: notification permission not granted, skipping")
                        return@launch
                    }
                    // Android 17 (API 37) requires ACCESS_LOCAL_NETWORK to bind to LAN
                    // interfaces. localhost-only mode does not need it because traffic stays
                    // within the app's UID. Cherry-picked from upstream 80186f5d.
                    if (Build.VERSION.SDK_INT >= 37 &&
                        !settings.webServerLocalhostOnly &&
                        ContextCompat.checkSelfPermission(
                            this@ClmaApp,
                            android.Manifest.permission.ACCESS_LOCAL_NETWORK
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        Log.w(TAG, "startWebServerIfEnabled: local network permission not granted, skipping")
                        return@launch
                    }
                    val intent = Intent(this@ClmaApp, WebServerService::class.java).apply {
                        action = WebServerService.ACTION_START
                        putExtra(WebServerService.EXTRA_PORT, settings.webServerPort)
                        putExtra(WebServerService.EXTRA_LOCALHOST_ONLY, settings.webServerLocalhostOnly)
                    }
                    startForegroundService(intent)
                }
            }.onFailure {
                Log.e(TAG, "startWebServerIfEnabled failed", it)
            }
        }
    }

    private fun createNotificationChannel() {
        val notificationManager = NotificationManagerCompat.from(this)
        val chatCompletedChannel = NotificationChannelCompat
            .Builder(
                CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID,
                NotificationManagerCompat.IMPORTANCE_HIGH
            )
            .setName(getString(R.string.notification_channel_chat_completed))
            .setVibrationEnabled(true)
            .build()
        notificationManager.createNotificationChannel(chatCompletedChannel)

        notificationManager.createNotificationChannel(
            NotificationChannelCompat.Builder(
                BOT_WAIT_NOTIFICATION_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW,
            ).setName(getString(R.string.bot_wait_channel)).build()
        )

        val chatLiveUpdateChannel = NotificationChannelCompat
            .Builder(
                CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID,
                NotificationManagerCompat.IMPORTANCE_LOW
            )
            .setName(getString(R.string.notification_channel_chat_live_update))
            .setVibrationEnabled(false)
            .build()
        notificationManager.createNotificationChannel(chatLiveUpdateChannel)

        val webServerChannel = NotificationChannelCompat
            .Builder(WEB_SERVER_NOTIFICATION_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(getString(R.string.notification_channel_web_server))
            .setVibrationEnabled(false)
            .setShowBadge(false)
            .build()
        notificationManager.createNotificationChannel(webServerChannel)

        val floatingBallChannel = NotificationChannelCompat
            .Builder(FLOATING_BALL_NOTIFICATION_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(getString(R.string.notification_channel_floating_ball))
            .setVibrationEnabled(false)
            .setShowBadge(false)
            .build()
        notificationManager.createNotificationChannel(floatingBallChannel)

        val botRoutineChannel = NotificationChannelCompat
            .Builder(com.clma.app.service.BOT_ROUTINE_NOTIFICATION_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName(getString(R.string.notification_channel_bot_routines))
            .setVibrationEnabled(true)
            .build()
        notificationManager.createNotificationChannel(botRoutineChannel)
    }

    override fun onTerminate() {
        super.onTerminate()
        get<AppScope>().cancel()
        stopService(Intent(this, WebServerService::class.java))
    }
}

class AppScope : CoroutineScope by CoroutineScope(
    SupervisorJob()
        + Dispatchers.Main
        + CoroutineName("AppScope")
        + CoroutineExceptionHandler { _, e ->
        Log.e(TAG, "AppScope exception", e)
    }
)
