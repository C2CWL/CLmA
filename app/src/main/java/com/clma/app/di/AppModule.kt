package com.clma.app.di

import kotlinx.serialization.json.Json
import com.clma.app.AppScope
import com.clma.app.data.ai.AILoggingManager
import com.clma.app.data.ai.tools.ChatToolFactory
import com.clma.app.data.ai.tools.LocalTools
import com.clma.app.data.ai.tools.local.BiometricResultBuffer
import com.clma.app.data.ai.tools.local.CameraResultBuffer
import com.clma.app.data.event.AppEventBus
import com.clma.app.data.ai.tools.local.InteractiveToolStreamer
import com.clma.app.data.repository.ScheduledJobRepository
import com.clma.app.data.repository.SshHostRepository
import com.clma.app.service.ChatService
import com.clma.app.service.CronJobScheduler
import com.clma.app.ui.pages.extensions.workspace.WorkspaceTerminalSessionManager
import com.clma.app.utils.EmojiData
import com.clma.app.utils.EmojiUtils
import com.clma.app.utils.JsonInstant
import com.clma.app.utils.SoundEffectPlayer
import com.clma.app.web.WebServerManager
import com.clma.tts.provider.TTSManager
import org.koin.dsl.module

val appModule = module {
    single<Json> { JsonInstant }

    single {
        AppEventBus()
    }

    single { com.clma.app.connectors.ConnectorStore(get()) }
    single { com.clma.app.connectors.ConnectorHttp(get()) }
    single { com.clma.app.connectors.GitHubConnector(get(), get()) }

    single { CameraResultBuffer() }
    single { BiometricResultBuffer() }
    // Phase 25 — NFC reader-mode + SAF directory-picker Activity bridges, and the SAF
    // tree-grant store backing the ExternalStorage tools.
    single { com.clma.app.data.ai.tools.local.NfcResultBuffer() }
    single { com.clma.app.data.ai.tools.local.SafPickerResultBuffer() }
    single { com.clma.app.data.storage.StorageVolumeGrantStore(get()) }

    single { com.clma.app.data.botmode.routine.RoutineStore(get()) }
    single { ScheduledJobRepository(get<com.clma.app.data.db.AppDatabase>().scheduledJobDao(), get()) }
    single { com.clma.app.data.repository.ScheduledJobRunRepository(get<com.clma.app.data.db.AppDatabase>().scheduledJobRunDao()) }
    single { com.clma.app.service.DirectModeActionRunner(get()) }
    single { CronJobScheduler(get(), get(), get(), get()) }
    single { SshHostRepository(get<com.clma.app.data.db.AppDatabase>().sshHostDao()) }
    single { com.clma.app.browser.BrowserPreferences(get()) }
    single { com.clma.app.data.preferences.TermuxPreferences(get()) }
    single { com.clma.app.data.preferences.ToolApprovalPreferences(get()) }
    single<com.clma.app.browser.BrowserScreenshotStreamer> { com.clma.app.browser.BrowserScreenshotStreamer.NoOp }
    single<InteractiveToolStreamer> { InteractiveToolStreamer.NoOp }

    // Phase 13: External Automation Intent API
    single { com.clma.app.automation.ExternalAutomationConfig(get()) }
    single {
        com.clma.app.automation.ExternalAutomationDispatcher(
            context = get(),
            config = get(),
            chatService = get(),
            conversationRepo = get(),
            settingsStore = get(),
            appScope = get(),
            // Phase 24 — unified AgentRun ledger writer.
            agentRunRepo = get(),
        )
    }

    // Phase 14: Reliability bundle
    single { com.clma.app.reliability.GitHubReleaseChecker(get()) }
    single { com.clma.app.reliability.BugReportBuilder(get()) }

    // Phase 11: Sub-agents
    single {
        com.clma.app.subagent.SubAgentRegistry(com.clma.app.subagent.SubAgentStore(
            java.io.File(get<android.content.Context>().noBackupFilesDir, "subagent-runs.json")
        ))
    }
    single {
        com.clma.app.subagent.SubAgentEngine(
            registry = get(),
            // chatService is resolved lazily inside SubAgentEngine to break the
            // ChatService→LocalTools→SubAgentEngine→ChatService cycle. See SubAgentEngine kdoc.
            conversationRepo = get(),
            settingsStore = get(),
            appScope = get(),
            // Phase 24 — unified AgentRun ledger writer. No DI cycle: AgentRunRepository
            // depends only on its DAO.
            agentRunRepo = get(),
            // P2-06b — the expert library, the source of truth for a dispatch's `agent` name.
            agentDefinitionRepository = get(),
            // P2-23 — read-only: only asked whether the configured archive folder still exists.
            folderRepository = get(),
            // P2-13 — read-only: the budget gate and the run usage read-back.
            usageLedger = get(),
        )
    }

    // Phase 16: Skill URL-import
    single {
        com.clma.app.skills.SkillUrlImporter(
            skillManager = get<com.clma.app.data.files.SkillManager>(),
            httpClient = com.clma.app.skills.SkillUrlImporter.defaultClient(get()),
        )
    }

    // Phase 19B: Skill isolation tester. Eager construction is safe here — ChatService
    // doesn't reach back into SkillTestRunner anywhere, so no DI cycle.
    single {
        com.clma.app.skills.SkillTestRunner(
            chatService = get(),
            skillManager = get(),
            conversationRepo = get(),
            settingsStore = get(),
        )
    }

    // Phase 18: JS skills (run_js + secrets store)
    single { com.clma.app.skills.js.JsSkillRunner(get()) }
    single { com.clma.app.skills.js.SkillSecretsStore(get()) }

    // T-07: named secrets a workflow action can reference as {{secret:NAME}} — keystore-backed
    // so the token never has to live inside the (plaintext, model-visible) workflow JSON.
    single { com.clma.app.workflow.secrets.WorkflowSecretsStore(get()) }
    single {
        com.clma.app.data.secrets.AgentSecretsStore(get()).also {
            // 工具输出脱敏需要读保险箱明文 (见 SecretVaultRegistry)
            com.clma.app.data.secrets.SecretVaultRegistry.install(it)
        }
    }

    // Phase 12: Workflows
    single {
        com.clma.app.workflow.repository.WorkflowRepository(
            workflowDao = get<com.clma.app.data.db.AppDatabase>().workflowDao(),
            workflowRunDao = get<com.clma.app.data.db.AppDatabase>().workflowRunDao(),
        )
    }
    single { com.clma.app.workflow.condition.ContextProvider(get()) }
    single { com.clma.app.workflow.execution.WorkflowActionRunner() }
    single {
        com.clma.app.workflow.execution.WorkflowEngine(
            repository = get(),
            settingsStore = get(),
            contextProvider = get(),
            actionRunner = get(),
        ).also { engine ->
            // Bridge for the repo to notify the engine on delete so the engine's per-workflow
            // lock map doesn't leak. Lazy because both singletons have to exist first.
            get<com.clma.app.workflow.repository.WorkflowRepository>().bindEngine(engine)
        }
    }
    single {
        com.clma.app.workflow.trigger.TriggerRegistry(
            context = get(),
            appScope = get(),
            workflowRepository = get(),
        )
    }

    single { com.clma.app.data.keyboard.KeyboardApiClient(get()) }

    single {
        LocalTools(
            usageRecordDao = get(),
            agentRunRepository = get(),
            context = get(),
            eventBus = get(),
            cameraResultBuffer = get(),
            biometricResultBuffer = get(),
            scheduledJobRepository = get(),
            scheduledJobRunRepository = get(),
            cronJobScheduler = get(),
            settingsStore = get(),
            sshHostRepository = get(),
            agentSecretsStore = get(),
            mcpManager = get(),
            externalAutomationConfig = get(),
            gitHubReleaseChecker = get(),
            bugReportBuilder = get(),
            agentDefinitionRepository = get(),
            subAgentEngine = get(),
            subAgentRegistry = get(),
            conversationRepo = get(),
            workflowRepository = get(),
            workflowEngine = get(),
            skillUrlImporter = get(),
            skillManager = get(),
            jsSkillRunner = get(),
            skillSecretsStore = get(),
            browserPreferences = get(),
            termuxPreferences = get(),
            interactiveToolStreamer = get(),
            nfcResultBuffer = get(),
            safPickerResultBuffer = get(),
            storageVolumeGrantStore = get(),
            okHttpClient = get(),
            keyboardApiClient = get(),
            botProfileStore = get(),
            // P2-33 image generation tools
            providerManager = get(),
            filesManager = get(),
            genMediaRepository = get(),
            gitHubConnector = get(),
            localVisionProvider = get(),
            localRuntimePreferences = get(),
        )
    }

    // In-app UpdateCard removed for CLmA: no UpdateChecker singleton.
    // GitHubReleaseChecker stays for the agent check_app_updates tool only.

    single {
        AppScope()
    }

    single<EmojiData> {
        EmojiUtils.loadEmoji(get())
    }

    single {
        TTSManager(get())
    }

    single {
        SoundEffectPlayer(get())
    }

    single {
        AILoggingManager(get(), get())
    }

    single {
        WorkspaceTerminalSessionManager(get(), get(), get())
    }

    // Phase 22A: Local-LLM on-device providers
    single { com.clma.locallm.LocalRuntimePreferences(get()) }
    single { com.clma.llamacpp.LlamaCppRuntime() }
    single { com.clma.llamacpp.LlamaCppProvider(context = get(), runtime = get(), prefs = get()) }

    single { com.clma.app.data.plugins.PluginRepository(context = get(), json = get()) }
    single { com.clma.app.data.plugins.CuratedRegistrySourceAdapter(context = get(), json = get()) }
    single { com.clma.app.data.plugins.DshGoMarketSourceAdapter(client = get()) }
    single { com.clma.app.data.plugins.GitHubTopicMarketSourceAdapter(client = get()) }
    single {
        com.clma.app.data.plugins.PluginMarketRepository(
            adapters = listOf(
                get<com.clma.app.data.plugins.CuratedRegistrySourceAdapter>(),
                get<com.clma.app.data.plugins.DshGoMarketSourceAdapter>(),
                get<com.clma.app.data.plugins.GitHubTopicMarketSourceAdapter>(),
            ),
        )
    }
    single {
        com.clma.app.data.plugins.PluginPackageAdapterRegistry(
            adapters = listOf(
                com.clma.app.data.plugins.McpServerPackageAdapter(),
                com.clma.app.data.plugins.NativeApkPackageAdapter(),
                com.clma.app.data.plugins.JsRuntimePackageAdapter(),
                com.clma.app.data.plugins.DshGoPackageAdapter(),
                com.clma.app.data.plugins.GitHubSourcePackageAdapter(),
            ),
        )
    }
    single {
        com.clma.app.data.plugins.PluginRuntimeAdapterRegistry(
            adapters = listOf(
                com.clma.app.data.plugins.McpClientRuntimeAdapter(),
                com.clma.app.data.plugins.NativeApkRuntimeAdapter(),
                com.clma.app.data.plugins.DshCliRuntimeAdapter(),
                com.clma.app.data.plugins.JsRuntimeAdapter(),
                com.clma.app.data.plugins.SourceOnlyRuntimeAdapter(),
            ),
        )
    }
    single {
        com.clma.app.data.plugins.PluginMarketDownloader(
            context = get(),
            client = get(),
        )
    }

    single {
        ChatToolFactory(
            json = get(),
            memoryRepository = get(),
            conversationRepository = get(),
            localTools = get(),
            mcpManager = get(),
            skillManager = get(),
            workspaceRepository = get(),
            pluginRepository = get(),
        )
    }

    single { com.clma.app.data.botmode.settings.BotModeSettingsStore(get<android.app.Application>()) }
    single { com.clma.app.data.botmode.settings.BotProfileStore(get<android.app.Application>()) }
    single { com.clma.app.data.botmode.local.BotLocalRuntime(get(), get(), get(), get(), get(), get(), get()) }

    single {
        ChatService(
            context = get(),
            appScope = get(),
            appEventBus = get(),
            settingsStore = get(),
            conversationRepo = get(),
            memoryRepository = get(),
            generationLoop = get(),
            translationHandler = get(),
            templateTransformer = get(),
            providerManager = get(),
            localTools = get(),
            chatToolFactory = get(),
            mcpManager = get(),
            filesManager = get(),
            skillManager = get(),
            toolApprovalPreferences = get(),
            botModeSettingsStore = get(),
            botProfileStore = get(),
            usageRecordDao = get(),
            ttsManager = get(),
            workspaceRepository = get(),
            folderRepository = get(),
        )
    }

    single {
        WebServerManager(
            context = get(),
            appScope = get(),
            chatService = get(),
            conversationRepo = get(),
            folderRepo = get(),
            settingsStore = get(),
            filesManager = get()
        )
    }

    single {
        com.clma.app.ui.pages.setting.doctor.DoctorChecks(
            context = get(),
            settingsStore = get(),
            workflowRepository = get(),
            scheduledJobRepository = get(),
            scheduledJobRunRepository = get(),
            conversationRepository = get(),
            database = get(),
            // Pass 3: surface the browser write-tools-enabled INFO row + profile-dir AutoFix.
            browserPreferences = get(),
            // Phase 25: surface the SAF granted-directories live count.
            storageVolumeGrantStore = get(),
            // llama.cpp model-file status row in the Doctor.
            localRuntimePreferences = get(),
            // Doctor refresh: skills.* and service.mcp_servers rows.
            skillManager = get(),
            mcpManager = get(),
            // P2-06b: the expert library behind the assistant.subagent_profiles row.
            agentDefinitionRepository = get(),
        )
    }
}
