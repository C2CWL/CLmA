package com.clma.app.data.ai.tools

import com.clma.app.data.model.isBot
import com.clma.app.data.model.MediaReadingSettings
import com.clma.app.data.botmode.activeLibraryIsBot
import com.clma.app.data.botmode.libraryScope
import com.clma.app.data.botmode.libraryScopeOf
import com.clma.app.data.botmode.withAssistantInLibrary
import android.content.Context
import com.whl.quickjs.wrapper.QuickJSContext
import com.whl.quickjs.wrapper.QuickJSObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.InstanceRuntimeSnapshot
import com.clma.app.data.ai.privacy.CloudTextMaskingSession
import com.clma.app.data.ai.tools.local.BiometricResultBuffer
import com.clma.app.data.ai.tools.local.CameraResultBuffer
import com.clma.app.data.ai.tools.local.InteractiveToolStreamer
import com.clma.app.data.ai.tools.local.audioInfoTool
import com.clma.app.data.ai.tools.local.batteryTool
import com.clma.app.data.ai.tools.local.callLogTool
import com.clma.app.data.ai.tools.local.cameraPhotoTool
// P2-33 image generation tools
import com.clma.app.data.ai.tools.local.editImageTool
import com.clma.app.data.ai.tools.local.generateImageTool
import com.clma.app.data.ai.tools.local.generateVideoTool
import com.clma.app.data.ai.tools.local.clickNodeTool
import com.clma.app.data.ai.tools.local.downloadTool
import com.clma.app.data.ai.tools.local.fingerprintTool
import com.clma.app.data.ai.tools.local.findNodeTool
import com.clma.app.data.ai.tools.local.getBrightnessTool
import com.clma.app.data.ai.tools.local.getVolumeTool
import com.clma.app.data.ai.tools.local.globalActionTool
import com.clma.app.data.ai.tools.local.listContactsTool
import com.clma.app.data.ai.tools.local.listSensorsTool
import com.clma.app.data.ai.tools.local.listSmsInboxTool
import com.clma.app.data.ai.tools.local.locationTool
import com.clma.app.data.ai.tools.local.longPressTool
import com.clma.app.data.ai.tools.local.mediaScannerTool
import com.clma.app.data.ai.tools.local.micRecorderTool
import com.clma.app.data.ai.tools.local.notificationTool
import com.clma.app.data.ai.tools.local.getMediaStatusTool
import com.clma.app.data.ai.tools.local.pauseMediaTool
import com.clma.app.data.ai.tools.local.playMediaTool
import com.clma.app.data.ai.tools.local.resumeMediaTool
import com.clma.app.data.ai.tools.local.seekMediaTool
import com.clma.app.data.ai.tools.local.readSensorTool
import com.clma.app.data.ai.tools.local.readWindowTreeTool
import com.clma.app.data.ai.tools.local.scrollTool
import com.clma.app.data.ai.tools.local.searchContactsTool
import com.clma.app.data.ai.tools.local.searchSmsTool
import com.clma.app.data.ai.tools.local.setBrightnessTool
import com.clma.app.data.ai.tools.local.setVolumeTool
import com.clma.app.data.ai.tools.local.shareTool
import com.clma.app.data.ai.tools.local.speechToTextTool
import com.clma.app.data.ai.tools.local.stopMediaTool
import com.clma.app.data.ai.tools.local.storageTool
import com.clma.app.data.ai.tools.local.swipeTool
import com.clma.app.data.ai.tools.local.takeScreenshotTool
import com.clma.app.data.ai.tools.local.tapTool
import com.clma.app.data.ai.tools.local.telephonyInfoTool
import com.clma.app.data.ai.tools.local.toastTool
import com.clma.app.data.ai.tools.local.torchTool
import com.clma.app.data.ai.tools.local.vibrateTool
import com.clma.app.data.ai.tools.local.wifiInfoTool
import com.clma.app.data.ai.tools.local.listSshHostsTool
import com.clma.app.data.ai.tools.local.requestSecretTool
import com.clma.app.data.ai.tools.local.secretDeleteTool
import com.clma.app.data.ai.tools.local.secretListTool
import com.clma.app.data.ai.tools.local.secretGenerateTool
import com.clma.app.data.ai.tools.local.secretShowTool
import com.clma.app.data.ai.tools.local.sshDownloadTool
import com.clma.app.data.ai.tools.local.sshExecSavedTool
import com.clma.app.data.ai.tools.local.sshUploadTool
import com.clma.app.data.ai.tools.local.REQUEST_SECRET_TOOL_NAME
import com.clma.app.data.secrets.AgentSecretsStore
import com.clma.app.data.ai.tools.local.writeTextFileTool
import com.clma.app.data.ai.tools.local.showImageTool
import com.clma.app.data.ai.tools.local.openFileTool
import com.clma.app.data.ai.tools.local.transcribeAudioFileTool
import com.clma.app.data.ai.tools.local.whisperStatusTool
import com.clma.app.data.ai.tools.local.listFilesTool
import com.clma.app.data.ai.tools.local.readFileTool
import com.clma.app.data.ai.tools.local.writeBinaryFileTool
import com.clma.app.data.ai.tools.local.deleteFileTool
import com.clma.app.data.ai.tools.local.moveFileTool
import com.clma.app.data.ai.tools.local.copyFileTool
import com.clma.app.data.ai.tools.local.createDirectoryTool
import com.clma.app.data.ai.tools.local.fileInfoTool
import com.clma.app.data.ai.tools.local.findFilesTool
import com.clma.app.data.ai.tools.local.dismissNotificationTool
import com.clma.app.data.ai.tools.local.listActiveNotificationsTool
import com.clma.app.data.ai.tools.local.listRecentNotificationsTool
import com.clma.app.data.ai.tools.local.notificationActionClickTool
import com.clma.app.data.ai.tools.local.notificationReplyTool
import com.clma.app.data.ai.tools.local.notificationStatusTool
import com.clma.app.data.ai.tools.local.batchCopyTool
import com.clma.app.data.ai.tools.local.batchMoveTool
import com.clma.app.data.ai.tools.local.batchDeleteTool
import com.clma.app.data.ai.tools.local.webFetchTool
import com.clma.app.data.ai.tools.local.webExtractTool
import com.clma.app.data.event.AppEvent
import com.clma.app.data.event.AppEventBus
import com.clma.app.utils.readClipboardText
import com.clma.app.utils.writeClipboardText
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

@Serializable
sealed class LocalToolOption {
    @Serializable
    @SerialName("javascript_engine")
    data object JavascriptEngine : LocalToolOption()

    @Serializable
    @SerialName("time_info")
    data object TimeInfo : LocalToolOption()

    @Serializable
    @SerialName("clipboard")
    data object Clipboard : LocalToolOption()

    @Serializable
    @SerialName("tts")
    data object Tts : LocalToolOption()

    @Serializable
    @SerialName("ask_user")
    data object AskUser : LocalToolOption()

    /** On-device secret vault + secure input (`request_secret` / `secret_list` / `secret_delete`). */
    @Serializable
    @SerialName("secrets")
    data object Secrets : LocalToolOption()

    @Serializable @SerialName("battery")        data object Battery        : LocalToolOption()

    @Serializable @SerialName("usage_ledger") data object UsageLedger : LocalToolOption()
    @Serializable @SerialName("audio_info")     data object AudioInfo      : LocalToolOption()
    @Serializable @SerialName("telephony_info") data object TelephonyInfo  : LocalToolOption()
    @Serializable @SerialName("wifi_info")      data object WifiInfo       : LocalToolOption()
    @Serializable @SerialName("sensors")        data object Sensors        : LocalToolOption()
    @Serializable @SerialName("storage_info")   data object StorageInfo    : LocalToolOption()
    @Serializable @SerialName("toast")          data object Toast          : LocalToolOption()
    @Serializable @SerialName("notification")   data object Notification   : LocalToolOption()
    @Serializable @SerialName("share")          data object Share          : LocalToolOption()
    @Serializable @SerialName("torch")          data object Torch          : LocalToolOption()
    @Serializable @SerialName("vibrate")        data object Vibrate        : LocalToolOption()
    @Serializable @SerialName("brightness")     data object Brightness     : LocalToolOption()
    @Serializable @SerialName("volume")         data object Volume         : LocalToolOption()
    @Serializable @SerialName("media_player")   data object MediaPlayer    : LocalToolOption()
    @Serializable @SerialName("media_scanner")  data object MediaScanner   : LocalToolOption()
    @Serializable @SerialName("download")       data object Download       : LocalToolOption()

    @Serializable @SerialName("location")        data object Location       : LocalToolOption()
    @Serializable @SerialName("contacts")        data object Contacts       : LocalToolOption()
    @Serializable @SerialName("call_log")        data object CallLog        : LocalToolOption()
    @Serializable @SerialName("sms_inbox")       data object SmsInbox       : LocalToolOption()
    @Serializable @SerialName("camera_photo")    data object CameraPhoto    : LocalToolOption()
    @Serializable @SerialName("mic_recorder")    data object MicRecorder    : LocalToolOption()
    @Serializable @SerialName("speech_to_text")  data object SpeechToText   : LocalToolOption()
    @Serializable @SerialName("fingerprint")     data object Fingerprint    : LocalToolOption()
    @Serializable @SerialName("cron_jobs")       data object CronJobs       : LocalToolOption()
    @Serializable @SerialName("ssh")             data object Ssh            : LocalToolOption()
    @Serializable @SerialName("shizuku")         data object Shizuku        : LocalToolOption()
    @Serializable @SerialName("screen_automation") data object ScreenAutomation : LocalToolOption()
    @Serializable @SerialName("app_launcher")      data object AppLauncher       : LocalToolOption()
    @Serializable @SerialName("termux")            data object Termux            : LocalToolOption()
    @Serializable @SerialName("notification_listener") data object NotificationListener : LocalToolOption()
    @Serializable @SerialName("local_vision") data object LocalVision : LocalToolOption()
    @Serializable @SerialName("files")               data object Files              : LocalToolOption()
    @Serializable @SerialName("mcp_control")         data object McpControl         : LocalToolOption()
    @Serializable @SerialName("external_automation") data object ExternalAutomation : LocalToolOption()
    @Serializable @SerialName("reliability")         data object Reliability        : LocalToolOption()
    @Serializable @SerialName("sub_agents")          data object SubAgents          : LocalToolOption()
    @Serializable @SerialName("cost_guards")         data object CostGuards         : LocalToolOption()
    @Serializable @SerialName("workflows")           data object Workflows          : LocalToolOption()
    @Serializable @SerialName("skill_import")        data object SkillImport        : LocalToolOption()
    @Serializable @SerialName("js_skills")           data object JsSkills           : LocalToolOption()
    @Serializable @SerialName("system_intents")      data object SystemIntents      : LocalToolOption()
    @Serializable @SerialName("browser")             data object Browser            : LocalToolOption()

    // Phase 25 — Phase 3 second cut + ExternalStorage + Archive.
    @Serializable @SerialName("sms_send")             data object SmsSend             : LocalToolOption()
    @Serializable @SerialName("wallpaper")            data object Wallpaper           : LocalToolOption()
    @Serializable @SerialName("keystore")             data object Keystore            : LocalToolOption()
    @Serializable @SerialName("nfc")                  data object Nfc                 : LocalToolOption()
    @Serializable @SerialName("external_storage")     data object ExternalStorage     : LocalToolOption()
    @Serializable @SerialName("archive")              data object Archive             : LocalToolOption()
    @Serializable @SerialName("keyboard_control")     data object KeyboardControl     : LocalToolOption()

    // P2-33 image generation tools
    @Serializable @SerialName("image_generation")     data object ImageGeneration     : LocalToolOption()
    @Serializable @SerialName("video_generation")     data object VideoGeneration     : LocalToolOption()

    // Virtual display: run apps off-screen without stealing foreground.
    @Serializable @SerialName("virtual_display")      data object VirtualDisplay      : LocalToolOption()

    // P2-37 model-roster tools (model_list / model_add / model_update / model_delete)
    @Serializable @SerialName("model_control")        data object ModelControl        : LocalToolOption()
    @Serializable @SerialName("github")               data object GitHub              : LocalToolOption()
}

/**
 * Deserializes a [LocalToolOption] list leniently: any entry whose "type" this build no longer
 * defines (for example an upstream-only tool such as `screen_time` that the fork removed) is
 * dropped instead of aborting the whole decode. Without this, restoring a backup exported from
 * a build with a different tool set fails the entire settings restore with
 * "Serializer for subclass '<type>' is not found in the polymorphic scope of 'LocalToolOption'"
 * (see the upstream-2.4.x restore path). Encoding is unchanged and known tools decode exactly
 * as before, so this only ever discards options this build could not represent anyway.
 */
object LenientLocalToolListSerializer : KSerializer<List<LocalToolOption>> {
    private val delegate = ListSerializer(LocalToolOption.serializer())

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: List<LocalToolOption>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<LocalToolOption> {
        // Per-element tolerance only applies to JSON; any other format uses the strict delegate
        // (settings are only ever (de)serialized as JSON in this app).
        val jsonDecoder = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        val element = jsonDecoder.decodeJsonElement()
        if (element !is JsonArray) {
            // Not the shape we expect; re-decode the same element strictly rather than guess.
            return jsonDecoder.json.decodeFromJsonElement(delegate, element)
        }
        return element.mapNotNull { item ->
            try {
                jsonDecoder.json.decodeFromJsonElement(LocalToolOption.serializer(), item)
            } catch (e: SerializationException) {
                null // a tool type this build does not define; drop it, don't fail the import
            }
        }
    }
}

private val TOP_TOOL_EXAMPLES: Map<String, String> = mapOf(
    // P2-33 image generation tools
    "generate_image" to "generate_image(prompt=\"a red panda on a bamboo branch, watercolor\")",
    // P2-33b video generation tool
    "generate_video" to "generate_video(prompt=\"a drone shot flying over a misty mountain lake at sunrise\")",

    "get_battery_status" to "get_battery_status()",
    "get_audio_info" to "get_audio_info()",
    "get_telephony_info" to "get_telephony_info()",
    "get_wifi_info" to "get_wifi_info()",
    "list_sensors" to "list_sensors()",
    "read_sensor" to "read_sensor(type=\"accelerometer\", duration_ms=500)",
    "get_storage_info" to "get_storage_info()",
    "show_toast" to "show_toast(text=\"Done\")",
    "post_notification" to "post_notification(title=\"Reminder\", body=\"Take a break\")",
    "share" to "share(text=\"Hello\")",
    "set_torch" to "set_torch(enabled=true)",
    "vibrate" to "vibrate(duration_ms=250)",
    "get_brightness" to "get_brightness()",
    "set_brightness" to "set_brightness(value=160)",
    "get_volume" to "get_volume(stream=\"media\")",
    "set_volume" to "set_volume(stream=\"media\", percent=50)",
    "play_media" to "play_media(source=\"file:///sdcard/Music/song.mp3\", title=\"Song\")",
    "stop_media" to "stop_media()",
    "pause_media" to "pause_media()",
    "resume_media" to "resume_media()",
)

internal fun appendTopToolExample(tool: Tool): Tool {
    val example = TOP_TOOL_EXAMPLES[tool.name] ?: return tool
    if (tool.description.contains("Example:", ignoreCase = true)) return tool
    return tool.copy(description = "${tool.description.trim()} Example: $example.")
}

internal fun appendHumanErrorToToolResult(part: UIMessagePart): UIMessagePart {
    if (part !is UIMessagePart.Text) return part
    val jsonObject = runCatching {
        Json.parseToJsonElement(part.text).jsonObject
    }.getOrNull() ?: return part
    if ("error" !in jsonObject) return part

    val detail = jsonObject["detail"] ?: jsonObject["reason"]
    val recovery = jsonObject["recovery"]
    val humanError = jsonObject["human_error"]?.jsonPrimitive?.contentOrNull
        ?: humanizeToolError(jsonObject)

    return part.copy(
        text = buildJsonObject {
            jsonObject["error"]?.let { put("error", it) }
            detail?.let { put("detail", it) }
            recovery?.let { put("recovery", it) }
            put("human_error", humanError)
            jsonObject.forEach { (key, value) ->
                if (key !in STANDARD_ERROR_KEYS) {
                    put(key, value)
                }
            }
        }.toString()
    )
}

internal fun addHumanErrorEnvelopes(tool: Tool): Tool = tool.copy(
    execute = { input ->
        tool.execute(input).map(::appendHumanErrorToToolResult)
    }
)

private fun humanizeToolError(jsonObject: JsonObject): String {
    val error = jsonObject["error"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val detail = jsonObject["detail"]?.jsonPrimitive?.contentOrNull
        ?: jsonObject["reason"]?.jsonPrimitive?.contentOrNull
        ?: jsonObject["recovery"]?.jsonPrimitive?.contentOrNull
    val readableError = error.replace('_', ' ').ifBlank { "Tool error" }
    return if (detail.isNullOrBlank()) {
        readableError.replaceFirstChar { char ->
            if (char.isLowerCase()) char.titlecase(Locale.US) else char.toString()
        }
    } else {
        "$readableError: $detail"
    }
}

private val STANDARD_ERROR_KEYS = setOf("error", "detail", "reason", "recovery", "human_error")

// Wall-clock cap for eval_javascript. QuickJS has no internal interrupt hook we can use here,
// so this is enforced from the coroutine side: past this the turn returns a structured timeout
// error and the isolated worker thread is left to wind down on its own.
private const val EVAL_JS_TIMEOUT_MS = 5_000L

class LocalTools(
    private val botProfileStore: com.clma.app.data.botmode.settings.BotProfileStore,
    private val context: Context,
    private val cloudTextMasking: CloudTextMaskingSession,
    private val usageRecordDao: com.clma.app.data.usage.UsageRecordDao,
    private val agentRunRepository: com.clma.app.data.agentrun.AgentRunRepository,
    private val eventBus: AppEventBus,
    private val cameraResultBuffer: CameraResultBuffer,
    private val biometricResultBuffer: BiometricResultBuffer,
    private val scheduledJobRepository: com.clma.app.data.repository.ScheduledJobRepository,
    private val scheduledJobRunRepository: com.clma.app.data.repository.ScheduledJobRunRepository,
    private val cronJobScheduler: com.clma.app.service.CronJobScheduler,
    private val settingsStore: com.clma.app.data.datastore.SettingsStore,
    private val sshHostRepository: com.clma.app.data.repository.SshHostRepository,
    private val agentSecretsStore: AgentSecretsStore,
    private val mcpManager: com.clma.app.data.ai.mcp.McpManager,
    private val externalAutomationConfig: com.clma.app.automation.ExternalAutomationConfig,
    private val gitHubReleaseChecker: com.clma.app.reliability.GitHubReleaseChecker,
    private val bugReportBuilder: com.clma.app.reliability.BugReportBuilder,
    // P2-06b — the expert library. Read as a blocking snapshot at tool-construction time (this
    // factory is not suspend) to list the experts `subagent_dispatch` may name, to feed
    // `subagent_list kind=experts`, and to back the three roster-write tools.
    private val agentDefinitionRepository: com.clma.app.data.agentdef.AgentDefinitionRepository,
    private val subAgentEngine: com.clma.app.subagent.SubAgentEngine,
    private val subAgentRegistry: com.clma.app.subagent.SubAgentRegistry,
    private val conversationRepo: com.clma.app.data.repository.ConversationRepository,
    private val workflowRepository: com.clma.app.workflow.repository.WorkflowRepository,
    private val workflowEngine: com.clma.app.workflow.execution.WorkflowEngine,
    private val skillUrlImporter: com.clma.app.skills.SkillUrlImporter,
    private val skillManager: com.clma.app.data.files.SkillManager,
    private val jsSkillRunner: com.clma.app.skills.js.JsSkillRunner,
    private val skillSecretsStore: com.clma.app.skills.js.SkillSecretsStore,
    // Browser per-tool toggle store. Pass 2 reads a [snapshotBlocking] of the map so each
    // tool factory gates its own registration on whether the user has flipped it on. Master
    // toggle ([LocalToolOption.Browser]) acts as the group on/off; per-tool toggles act as
    // a sub-allow-list. Both must be true for a tool to register.
    private val browserPreferences: com.clma.app.browser.BrowserPreferences,
    // TermuxPreferences is injected here solely to force Koin to construct it at first tool
    // use (same trick as browserPreferences above). Koin singles are lazy; without this
    // constructor reference the singleton — and its init{} sync seed + async collectors —
    // would never build in headless sessions that skip Settings -> Termux.
    @Suppress("UNUSED_PARAMETER")
    termuxPreferences: com.clma.app.data.preferences.TermuxPreferences,
    // Post-action screenshot streamer for headless mode (Telegram bot / cron / sub-agent).
    // Injected rather than Koin-resolved inside each factory so JVM tests can pass a mock.
    private val interactiveToolStreamer: InteractiveToolStreamer,
    // Phase 25 — NFC / SAF Activity-bridge buffers + the SAF tree-grant store.
    private val nfcResultBuffer: com.clma.app.data.ai.tools.local.NfcResultBuffer,
    private val safPickerResultBuffer: com.clma.app.data.ai.tools.local.SafPickerResultBuffer,
    private val storageVolumeGrantStore: com.clma.app.data.storage.StorageVolumeGrantStore,
    // Shared OkHttp singleton (NetworkChangeMonitor-registered) — backs the web_fetch tool.
    private val okHttpClient: okhttp3.OkHttpClient,
    // agent-keyboard IPC client — backs the keyboard_* tools (drives the active text field).
    private val keyboardApiClient: com.clma.app.data.keyboard.KeyboardApiClient,
    // P2-33 image generation tools — the same provider + gallery stack ImgGenVM uses;
    // these two tools are just a second caller of it.
    private val providerManager: com.clma.ai.provider.ProviderManager,
    private val filesManager: com.clma.app.data.files.FilesManager,
    private val genMediaRepository: com.clma.app.data.repository.GenMediaRepository,
    private val gitHubConnector: com.clma.app.connectors.GitHubConnector,
    private val localVisionProvider: com.clma.llamacpp.LlamaCppProvider,
    private val localRuntimePreferences: com.clma.locallm.LocalRuntimePreferences,
) {
    val javascriptTool by lazy {
        Tool(
            name = "eval_javascript",
            description = """
                Execute JavaScript code using QuickJS engine (ES2020).
                The result is the value of the last expression in the code.
                For calculations with decimals, use toFixed() to control precision.
                Console output (log/info/warn/error) is captured and returned in 'logs' field.
                No DOM or Node.js APIs available.
                Example: '1 + 2' returns 3; 'const x = 5; x * 2' returns 10.
            """.trimIndent().replace("\n", " "),
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("code", buildJsonObject {
                            put("type", "string")
                            put("description", "The JavaScript code to execute")
                        })
                    },
                    required = listOf("code")
                )
            },
            execute = {
                val code = it.jsonObject["code"]?.jsonPrimitive?.contentOrNull

                // QuickJSContext is thread-affine: the native context must be created, used,
                // and destroyed on the same thread, and evaluate() blocks in native code that
                // a coroutine cancellation cannot interrupt. So we run the whole lifecycle on a
                // dedicated single-use daemon thread (NOT a shared dispatcher — an infinite loop
                // there would starve every other coroutine), build the entire result payload on
                // that thread (stringify() is also a native, thread-affine call), and hand back a
                // finished String. The suspend body then awaits that String under a wall-clock
                // timeout: if the script spins forever the turn still returns instead of hanging.
                val done = CompletableDeferred<String>()
                Thread {
                    val logs = arrayListOf<String>()
                    var context: QuickJSContext? = null
                    try {
                        context = QuickJSContext.create()
                        // Sane bounds so a runaway script can't OOM or blow the native stack
                        // before the wall-clock timeout fires. 64 MiB heap / 512 KiB stack.
                        context.setMemoryLimit(64 * 1024 * 1024)
                        context.setMaxStackSize(512 * 1024)
                        context.setConsole(object : QuickJSContext.Console {
                            override fun log(info: String?) {
                                logs.add("[LOG] $info")
                            }

                            override fun info(info: String?) {
                                logs.add("[INFO] $info")
                            }

                            override fun warn(info: String?) {
                                logs.add("[WARN] $info")
                            }

                            override fun error(info: String?) {
                                logs.add("[ERROR] $info")
                            }
                        })
                        val result = context.evaluate(code)
                        val payload = buildJsonObject {
                            if (logs.isNotEmpty()) {
                                put("logs", JsonPrimitive(logs.joinToString("\n")))
                            }
                            put(
                                key = "result",
                                element = when (result) {
                                    null -> JsonNull
                                    is QuickJSObject -> JsonPrimitive(result.stringify())
                                    else -> JsonPrimitive(result.toString())
                                }
                            )
                        }
                        done.complete(payload.toString())
                    } catch (e: Throwable) {
                        // Surface the JS/engine error as a structured payload rather than
                        // crashing the worker thread silently.
                        val payload = buildJsonObject {
                            if (logs.isNotEmpty()) {
                                put("logs", JsonPrimitive(logs.joinToString("\n")))
                            }
                            put("error", JsonPrimitive(e.message ?: e.toString()))
                        }
                        done.complete(payload.toString())
                    } finally {
                        // Always tear down the native context, on every path, on the same
                        // thread that created it. destroy() is idempotent (guards on a
                        // `destroyed` flag), so calling it after a failed create() is safe.
                        try {
                            context?.destroy()
                        } catch (_: Throwable) {
                            // Best-effort cleanup; nothing actionable if teardown itself fails.
                        }
                    }
                }.apply {
                    name = "eval-js-${System.nanoTime()}"
                    isDaemon = true
                    start()
                }

                val payload = withTimeoutOrNull(EVAL_JS_TIMEOUT_MS) { done.await() }
                    ?: buildJsonObject {
                        put(
                            "error",
                            JsonPrimitive(
                                "JavaScript execution exceeded ${EVAL_JS_TIMEOUT_MS}ms and was abandoned. " +
                                    "Avoid infinite loops or long-running computations."
                            )
                        )
                    }.toString()
                // On timeout the daemon thread is left running until the script finishes; it is
                // isolated (its own thread, bounded heap/stack) and cannot block the dispatcher.
                listOf(UIMessagePart.Text(payload))
            }
        )
    }

    val timeTool by lazy {
        Tool(
            name = "get_time_info",
            description = """
                Get the current local date and time info from the device.
                Returns year/month/day, weekday, ISO date/time strings, timezone, and timestamp.
            """.trimIndent().replace("\n", " "),
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject { }
                )
            },
            execute = {
                val customTz = settingsStore.settingsFlow.value.customTimezone
                val zoneId = customTz?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
                val now = ZonedDateTime.now(zoneId)
                val date = now.toLocalDate()
                val time = now.toLocalTime().withNano(0)
                val weekday = now.dayOfWeek
                val payload = buildJsonObject {
                    put("year", date.year)
                    put("month", date.monthValue)
                    put("day", date.dayOfMonth)
                    put("weekday", weekday.getDisplayName(TextStyle.FULL, Locale.getDefault()))
                    put("weekday_en", weekday.getDisplayName(TextStyle.FULL, Locale.ENGLISH))
                    put("weekday_index", weekday.value)
                    put("date", date.toString())
                    put("time", time.toString())
                    put("datetime", now.withNano(0).toString())
                    put("timezone", now.zone.id)
                    put("utc_offset", now.offset.id)
                    put("timestamp_ms", now.toInstant().toEpochMilli())
                }
                listOf(UIMessagePart.Text(payload.toString()))
            }
        )
    }

    val clipboardTool by lazy {
        Tool(
            name = "clipboard_tool",
            description = """
                Read or write plain text from the device clipboard.
                Use action: read or write. For write, provide text.
                Do NOT write to the clipboard unless the user has explicitly requested it.
            """.trimIndent().replace("\n", " "),
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "string")
                            put(
                                "enum",
                                kotlinx.serialization.json.buildJsonArray {
                                    add("read")
                                    add("write")
                                }
                            )
                            put("description", "Operation to perform: read or write")
                        })
                        put("text", buildJsonObject {
                            put("type", "string")
                            put("description", "Text to write to the clipboard (required for write)")
                        })
                    },
                    required = listOf("action")
                )
            },
            execute = {
                val params = it.jsonObject
                val action = params["action"]?.jsonPrimitive?.contentOrNull ?: error("action is required")
                when (action) {
                    "read" -> {
                        val text = context.readClipboardText()
                        val hits = com.clma.app.data.ai.tools.local
                            .SensitiveContentDetector.scan(text)
                        val payload = buildJsonObject {
                            put("text", text)
                            if (hits.isNotEmpty()) {
                                put("sensitive_content_detected", true)
                                put(
                                    "warning",
                                    "Clipboard appears to contain sensitive content " +
                                        "(${hits.joinToString { it.name.lowercase() }}). " +
                                        "Do NOT echo the value back to the user, log it, " +
                                        "or include it in summaries or URLs unless they " +
                                        "explicitly ask for it."
                                )
                            }
                        }
                        listOf(UIMessagePart.Text(payload.toString()))
                    }

                    "write" -> {
                        val text = params["text"]?.jsonPrimitive?.contentOrNull ?: error("text is required")
                        context.writeClipboardText(text)
                        val payload = buildJsonObject {
                            put("success", true)
                            put("text", text)
                        }
                        listOf(UIMessagePart.Text(payload.toString()))
                    }

                    else -> error("unknown action: $action, must be one of [read, write]")
                }
            }
        )
    }

    val ttsTool by lazy {
        Tool(
            name = "text_to_speech",
            description = """
                Speak text aloud to the user using the device's text-to-speech engine.
                Use this when the user asks you to read something aloud, or when audio output is appropriate.
                The tool returns immediately; audio plays in the background on the device.
                Provide natural, readable text without markdown formatting.
            """.trimIndent().replace("\n", " "),
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("text", buildJsonObject {
                            put("type", "string")
                            put("description", "The text to speak aloud")
                        })
                    },
                    required = listOf("text")
                )
            },
            execute = {
                val text = it.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                    ?: error("text is required")
                eventBus.emit(AppEvent.Speak(text))
                val payload = buildJsonObject {
                    put("success", true)
                }
                listOf(UIMessagePart.Text(payload.toString()))
            }
        )
    }

    val askUserTool by lazy {
        Tool(
            name = "ask_user",
            description = """
                Ask the user one or more questions when you need clarification, additional information, or confirmation.
                Each question can optionally provide a list of suggested options for the user to choose from.
                The user may select an option or provide their own free-text answer for each question.
                The answers will be returned as a JSON object mapping question IDs to the user's responses.
            """.trimIndent().replace("\n", " "),
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("questions", buildJsonObject {
                            put("type", "array")
                            put("description", "List of questions to ask the user")
                            put("items", buildJsonObject {
                                put("type", "object")
                                put("properties", buildJsonObject {
                                    put("id", buildJsonObject {
                                        put("type", "string")
                                        put("description", "Unique identifier for this question")
                                    })
                                    put("question", buildJsonObject {
                                        put("type", "string")
                                        put("description", "The question text to display to the user")
                                    })
                                    put("options", buildJsonObject {
                                        put("type", "array")
                                        put(
                                            "description",
                                            "Optional list of suggested options for the user to choose from"
                                        )
                                        put("items", buildJsonObject {
                                            put("type", "string")
                                        })
                                    })
                                    put("selection_type", buildJsonObject {
                                        put("type", "string")
                                        put(
                                            "enum",
                                            kotlinx.serialization.json.buildJsonArray {
                                                add("text")
                                                add("single")
                                                add("multi")
                                            }
                                        )
                                        put(
                                            "description",
                                            "Answer type: text (free text input, default), single (select exactly one option), multi (select one or more options)"
                                        )
                                    })
                                })
                                put("required", kotlinx.serialization.json.buildJsonArray {
                                    add("id")
                                    add("question")
                                })
                            })
                        })
                    },
                    required = listOf("questions")
                )
            },
            needsApproval = { input ->
                val questions = runCatching { input.jsonObject["questions"] as? JsonArray }.getOrNull()
                questions != null && questions.any { q ->
                    runCatching {
                        !q.jsonObject["question"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                    }.getOrDefault(false)
                }
            },
            execute = { input ->
                val questions = runCatching { input.jsonObject["questions"] as? JsonArray }.getOrNull()
                val hasValidQuestions = questions != null && questions.any { q ->
                    runCatching {
                        !q.jsonObject["question"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                    }.getOrDefault(false)
                }
                if (!hasValidQuestions) {
                    return@Tool listOf(
                        UIMessagePart.Text(
                            buildJsonObject {
                                put("error", "invalid_tool_args")
                                put(
                                    "detail",
                                    "Invalid ask_user call: 'questions' array must contain at least one question with non-blank 'question' text."
                                )
                                put(
                                    "recovery",
                                    "Provide a non-empty 'questions' array where each item has 'id' and 'question', or ask the user directly in your reply text."
                                )
                            }.toString()
                        )
                    )
                }
                // Reached only when no human-in-the-loop surface intercepted this call. The
                // in-app question card and the Telegram clarify flow both handle ask_user before
                // execute() runs; any other context (cron jobs, sub-agents) has nobody to answer,
                // so return a graceful envelope telling the model to ask in plain text rather than
                // throwing an opaque tool_failed.
                listOf(
                    UIMessagePart.Text(
                        buildJsonObject {
                            put("error", "ask_user_unavailable")
                            put(
                                "detail",
                                "Interactive questions aren't available in this context. Ask your question in your normal reply text instead; the user will read it and answer."
                            )
                        }.toString()
                    )
                )
            }
        )
    }

    fun getTools(
        options: List<LocalToolOption>,
        invocationContext: ToolInvocationContext = ToolInvocationContext.EMPTY,
        disabledToolNames: Set<String> = emptySet(),
        enabledSshHosts: Set<String> = emptySet(),
        filterUnavailable: Boolean = true,
        mediaReading: MediaReadingSettings = MediaReadingSettings(),
    ): List<Tool> {
        val tools = mutableListOf<Tool>()
        tools.add(com.clma.app.data.ai.tools.local.readAttachmentTool(context) { cloudTextMasking.maskToolText(it) })
        if (!invocationContext.isHeadless) {
            val callerWorkspaceId = invocationContext.callerAssistantId?.let { callerId ->
                settingsStore.settingsFlow.value.assistants.find { it.id.toString() == callerId }?.workspaceId?.toString()
            }
            tools.add(com.clma.app.data.ai.tools.local.deliverFileTool(context, invocationContext, callerWorkspaceId))
        }
        if (options.contains(LocalToolOption.JavascriptEngine)) {
            tools.add(javascriptTool)
        }
        if (options.contains(LocalToolOption.TimeInfo)) {
            tools.add(timeTool)
        }
        if (options.contains(LocalToolOption.Clipboard)) {
            tools.add(clipboardTool)
        }
        if (options.contains(LocalToolOption.Tts)) {
            tools.add(ttsTool)
        }
        if (options.contains(LocalToolOption.AskUser)) {
            tools.add(askUserTool)
        }
        if (options.contains(LocalToolOption.Secrets)) {
            tools.add(requestSecretTool())
            tools.add(secretListTool(agentSecretsStore))
            tools.add(secretGenerateTool(agentSecretsStore))
            tools.add(secretShowTool(agentSecretsStore))
            tools.add(secretDeleteTool(agentSecretsStore))
        }
        if (options.contains(LocalToolOption.Battery)) {
            tools.add(batteryTool(context))
        }

        val callerId = invocationContext.callerAssistantId ?: settingsStore.settingsFlow.value
            .let { it.withAssistantInLibrary(it.activeLibraryIsBot()).assistantId.toString() }
        val scope = {
            val settings = settingsStore.settingsFlow.value
            val caller = runCatching { kotlin.uuid.Uuid.parse(callerId) }.getOrNull()
            if (caller == null) settings.libraryScope(settings.activeLibraryIsBot())
            else settings.libraryScopeOf(caller)
        }
        if (options.contains(LocalToolOption.UsageLedger)) {
            tools.add(com.clma.app.data.usage.usageExportTool(usageRecordDao, scope) { raw ->
                runCatching { kotlin.uuid.Uuid.parse(raw) }.getOrNull()
                    ?.let { conversationRepo.getAssistantIdOfConversation(it)?.toString() }
            })
            tools.add(com.clma.app.data.usage.usageGetPricesTool(settingsStore))
            tools.add(com.clma.app.data.usage.usageSetPricesTool(settingsStore, agentRunRepository))
        }
        if (options.contains(LocalToolOption.AudioInfo)) {
            tools.add(audioInfoTool(context))
        }
        if (options.contains(LocalToolOption.TelephonyInfo)) {
            tools.add(telephonyInfoTool(context))
        }
        if (options.contains(LocalToolOption.WifiInfo)) {
            tools.add(wifiInfoTool(context))
        }
        if (options.contains(LocalToolOption.Sensors)) {
            tools.add(listSensorsTool(context))
            tools.add(readSensorTool(context))
        }
        if (options.contains(LocalToolOption.StorageInfo)) {
            tools.add(storageTool(context))
        }
        if (options.contains(LocalToolOption.Toast)) {
            tools.add(toastTool(context, invocationContext, interactiveToolStreamer))
        }
        if (options.contains(LocalToolOption.Notification)) {
            tools.add(notificationTool(context, invocationContext, interactiveToolStreamer))
        }
        if (options.contains(LocalToolOption.Share)) {
            tools.add(shareTool(context, invocationContext, interactiveToolStreamer))
        }
        if (options.contains(LocalToolOption.Torch)) {
            tools.add(torchTool(context))
        }
        if (options.contains(LocalToolOption.Vibrate)) {
            tools.add(vibrateTool(context))
        }
        if (options.contains(LocalToolOption.Brightness)) {
            tools.add(getBrightnessTool(context))
            tools.add(setBrightnessTool(context, invocationContext, interactiveToolStreamer))
        }
        if (options.contains(LocalToolOption.Volume)) {
            tools.add(getVolumeTool(context))
            tools.add(setVolumeTool(context, invocationContext, interactiveToolStreamer))
        }
        if (options.contains(LocalToolOption.MediaPlayer)) {
            tools.add(playMediaTool(context, invocationContext, interactiveToolStreamer))
            tools.add(stopMediaTool(context))
            tools.add(pauseMediaTool(context))
            tools.add(resumeMediaTool(context))
            tools.add(seekMediaTool(context))
            tools.add(getMediaStatusTool())
        }
        if (options.contains(LocalToolOption.MediaScanner)) {
            tools.add(mediaScannerTool(context))
        }
        if (options.contains(LocalToolOption.Download)) {
            tools.add(downloadTool(context))
            tools.add(writeTextFileTool(context))
        }
        if (options.contains(LocalToolOption.Location)) {
            tools.add(locationTool(context))
        }
        if (options.contains(LocalToolOption.Contacts)) {
            tools.add(searchContactsTool(context))
            tools.add(listContactsTool(context))
        }
        if (options.contains(LocalToolOption.CallLog)) {
            tools.add(callLogTool(context))
        }
        if (options.contains(LocalToolOption.SmsInbox)) {
            tools.add(listSmsInboxTool(context))
            tools.add(searchSmsTool(context))
        }
        if (options.contains(LocalToolOption.CameraPhoto)) {
            tools.add(cameraPhotoTool(context, cameraResultBuffer))
        }
        if (options.contains(LocalToolOption.MicRecorder)) {
            tools.add(micRecorderTool(context))
        }
        if (options.contains(LocalToolOption.SpeechToText)) {
            tools.add(speechToTextTool(context))
        }
        if (options.contains(LocalToolOption.Fingerprint)) {
            tools.add(fingerprintTool(context, biometricResultBuffer))
        }
        if (options.contains(LocalToolOption.Ssh) && enabledSshHosts.isNotEmpty()) {
            tools.add(listSshHostsTool(sshHostRepository, enabledSshHosts))
            tools.add(sshExecSavedTool(context, sshHostRepository, agentSecretsStore, enabledSshHosts))
            val sshWorkspaceId = invocationContext.callerAssistantId?.let { callerId ->
                settingsStore.settingsFlow.value.assistants
                    .find { it.id.toString() == callerId }
                    ?.workspaceId
                    ?.toString()
            }
            tools.add(sshUploadTool(context, sshHostRepository, enabledSshHosts, sshWorkspaceId))
            tools.add(sshDownloadTool(context, sshHostRepository, enabledSshHosts, sshWorkspaceId))
        }
        if (options.contains(LocalToolOption.Shizuku)) {
            tools.add(com.clma.app.data.ai.tools.local.shizukuExecTool(context))
        }
        if (options.contains(LocalToolOption.VirtualDisplay)) {
            tools.add(com.clma.app.data.ai.tools.local.virtualDisplayCreateTool(context))
            tools.add(com.clma.app.data.ai.tools.local.virtualDisplayDestroyTool())
            tools.add(com.clma.app.data.ai.tools.local.virtualDisplayListTool())
            tools.add(com.clma.app.data.ai.tools.local.virtualDisplayLaunchTool(context))
            tools.add(com.clma.app.data.ai.tools.local.virtualDisplayTapTool(context))
            tools.add(com.clma.app.data.ai.tools.local.virtualDisplaySwipeTool(context))
            tools.add(com.clma.app.data.ai.tools.local.virtualDisplayKeyTool(context))
            tools.add(com.clma.app.data.ai.tools.local.virtualDisplayTextTool(context))
        }
        if (options.contains(LocalToolOption.CronJobs)) {
            tools.add(com.clma.app.data.ai.tools.local.scheduleJobTool(scheduledJobRepository, cronJobScheduler, callerId, scope,
                knownToolNamesProvider = { tools.map { it.name } }))
            tools.add(com.clma.app.data.ai.tools.local.listJobsTool(scheduledJobRepository, scope))
            tools.add(com.clma.app.data.ai.tools.local.deleteJobTool(scheduledJobRepository, scheduledJobRunRepository, cronJobScheduler, scope))
            tools.add(com.clma.app.data.ai.tools.local.pauseJobTool(scheduledJobRepository, cronJobScheduler, scope))
            tools.add(com.clma.app.data.ai.tools.local.resumeJobTool(scheduledJobRepository, cronJobScheduler, scope))
            tools.add(com.clma.app.data.ai.tools.local.triggerJobNowTool(scheduledJobRepository, cronJobScheduler, scope))
            tools.add(com.clma.app.data.ai.tools.local.getJobHistoryTool(scheduledJobRepository, scheduledJobRunRepository, scope))
        }
        if (options.contains(LocalToolOption.ScreenAutomation)) {
            tools.add(tapTool(invocationContext, interactiveToolStreamer))
            tools.add(longPressTool(invocationContext, interactiveToolStreamer))
            tools.add(swipeTool(invocationContext, interactiveToolStreamer))
            tools.add(readWindowTreeTool(invocationContext, interactiveToolStreamer))
            if (!invocationContext.isHeadless) tools.add(com.clma.app.data.ai.tools.local.waitForTool())
            tools.add(findNodeTool(invocationContext, interactiveToolStreamer))
            tools.add(clickNodeTool(invocationContext, interactiveToolStreamer))
            tools.add(com.clma.app.data.ai.tools.local.setTextTool(invocationContext, interactiveToolStreamer))
            tools.add(scrollTool(invocationContext, interactiveToolStreamer))
            tools.add(globalActionTool(invocationContext, interactiveToolStreamer))
            tools.add(takeScreenshotTool(context))  // take_screenshot IS the screenshot; skip auto-stream
            tools.add(com.clma.app.data.ai.tools.local.wakeScreenTool(context))
        }
        if (options.contains(LocalToolOption.AppLauncher)) {
            tools.add(com.clma.app.data.ai.tools.local.launchAppTool(context, invocationContext, interactiveToolStreamer))
            tools.add(com.clma.app.data.ai.tools.local.listInstalledAppsTool(context))
            tools.add(com.clma.app.data.ai.tools.local.listAppActivitiesTool(context))
            tools.add(com.clma.app.data.ai.tools.local.launchActivityTool(context, invocationContext, interactiveToolStreamer))
            tools.add(com.clma.app.data.ai.tools.local.openUrlTool(context, invocationContext, interactiveToolStreamer))
        }
        if (options.contains(LocalToolOption.Termux)) {
            tools.add(com.clma.app.data.ai.tools.local.termuxRunCommandTool(context))
            // Persistent interactive (tmux-backed) sessions: ssh-with-prompts, sudo, REPLs,
            // stateful shells. start is approval-gated; send is hardline-guarded per call.
            tools.add(com.clma.app.data.ai.tools.local.termuxSessionStartTool(context))
            tools.add(com.clma.app.data.ai.tools.local.termuxSessionSendTool(context))
            tools.add(com.clma.app.data.ai.tools.local.termuxSessionReadTool(context))
            tools.add(com.clma.app.data.ai.tools.local.termuxSessionKillTool(context))
            tools.add(com.clma.app.data.ai.tools.local.termuxSessionListTool(context))
            // transcribe_audio_file shells out to whisper-cli via Termux's RUN_COMMAND
            // service — it has a hard transitive dependency on Termux being present. No
            // separate toggle; it lives under the Termux toggle.
            tools.add(transcribeAudioFileTool(context))
            // whisper_status is a free read-only pre-flight check — no approval needed.
            // The LLM calls this BEFORE attempting transcription to know what's set up.
            tools.add(whisperStatusTool(context, settingsStore))
        }
        if (options.contains(LocalToolOption.NotificationListener)) {
            tools.add(listRecentNotificationsTool())
            tools.add(listActiveNotificationsTool())
            tools.add(dismissNotificationTool())
            tools.add(notificationActionClickTool())
            tools.add(notificationReplyTool())
            tools.add(notificationStatusTool())
        }
        if (options.contains(LocalToolOption.LocalVision)) {
            tools.add(com.clma.app.data.ai.tools.local.recognizeLocalMediaTool(
                context, localVisionProvider, localRuntimePreferences, mediaReading,
            ))
        }
        if (options.contains(LocalToolOption.Files)) {
            tools.add(listFilesTool())
            tools.add(readFileTool())
            tools.add(writeBinaryFileTool())
            tools.add(deleteFileTool())
            tools.add(moveFileTool())
            tools.add(copyFileTool())
            tools.add(createDirectoryTool())
            tools.add(fileInfoTool())
            tools.add(findFilesTool())
            tools.add(showImageTool(context, invocationContext.modelCanSeeImages))  // inline image display; no separate auto-stream needed
            tools.add(openFileTool(context, invocationContext, interactiveToolStreamer))
            // Batch ops (item 5.5) — list-or-glob copy / move / delete. Same toggle group
            // as the single-path file tools; every path still goes through PathSafetyGuard.
            tools.add(batchCopyTool())
            tools.add(batchMoveTool())
            tools.add(batchDeleteTool())
        }
        if (options.contains(LocalToolOption.McpControl)) {
            tools.add(com.clma.app.data.ai.mcp.control.mcpListTool(settingsStore, mcpManager))
            tools.add(com.clma.app.data.ai.mcp.control.mcpGetTool(settingsStore, mcpManager))
            tools.add(com.clma.app.data.ai.mcp.control.mcpAddTool(settingsStore, mcpManager))
            tools.add(com.clma.app.data.ai.mcp.control.mcpUpdateTool(settingsStore, mcpManager))
            tools.add(com.clma.app.data.ai.mcp.control.mcpDeleteTool(settingsStore, mcpManager))
            tools.add(com.clma.app.data.ai.mcp.control.mcpSetEnabledTool(settingsStore, mcpManager))
            tools.add(com.clma.app.data.ai.mcp.control.mcpTestTool(settingsStore, mcpManager))
            tools.add(com.clma.app.data.ai.mcp.control.mcpListToolsTool(settingsStore, mcpManager))
            tools.add(com.clma.app.data.ai.mcp.control.mcpSetToolApprovalTool(settingsStore))
        }
        if (options.contains(LocalToolOption.ExternalAutomation)) {
            tools.add(com.clma.app.automation.externalAutomationStatusTool(externalAutomationConfig))
            tools.add(com.clma.app.automation.externalAutomationSetEnabledTool(externalAutomationConfig))
            tools.add(com.clma.app.automation.externalAutomationAddTrustedPackageTool(externalAutomationConfig))
            tools.add(com.clma.app.automation.externalAutomationRemoveTrustedPackageTool(externalAutomationConfig))
        }
        // Built-in update check: always on, never a user toggle and never listed in the
        // per-tool overrides (see [HIDDEN_TOOL_NAMES]) — it backs the app's own update
        // path, not an optional capability. The Reliability group keeps diagnostic tools.
        tools.add(com.clma.app.reliability.checkAppUpdatesTool(gitHubReleaseChecker))
        if (options.contains(LocalToolOption.Reliability)) {
            tools.add(com.clma.app.reliability.generateBugReportTool(context, bugReportBuilder))
            tools.add(com.clma.app.reliability.readAppLogsTool())
        }
        if (options.contains(LocalToolOption.SubAgents) &&
            !invocationContext.isHeadless && !invocationContext.isDelegatedConversation
        ) {
            // Pass the caller context so the recursion guard inside SubAgentEngine.dispatch
            // can fire — the dispatch tool itself can't read its own coroutine context, but
            // ChatService / cron / workflow / external-automation know who's calling at the
            // moment they construct the tool list. The expert list comes from the library's
            // blocking snapshot (this factory is not suspend), so the `agent` parameter and the
            // names it advertises always describe the current roster.
            val definitions = agentDefinitionRepository.snapshotBlocking()
            // Every posture keeps the dispatch tools registered. NEVER is a posture ("don't
            // delegate unless the user explicitly asks"), not a capability kill switch: hiding
            // the tools made an explicit "派个子代理去查" impossible to honour. The runtime
            // policy line and the tool descriptions carry the NEVER restriction, and the engine
            // applies the most conservative caps. Headless / delegated callers are still
            // excluded by the outer condition above, so no unattended fan-out is introduced.
            tools.add(
                com.clma.app.subagent.subagentDispatchTool(
                    subAgentEngine,
                    invocationContext,
                    definitions,
                )
            )
            // Batch form of the same engine call: several tasks, one confirmation, results
            // aggregated. Same posture and same profile as the single dispatch above.
            tools.add(
                com.clma.app.subagent.missionDispatchTool(
                    subAgentEngine,
                    invocationContext,
                    definitions,
                )
            )
            tools.add(com.clma.app.subagent.subagentListTool(subAgentRegistry, definitions, invocationContext))
            // P2-06b — the roster write tools. Registered alongside the reads; each one prompts
            // per call and refuses outright in a headless conversation.
            tools.add(
                com.clma.app.subagent.subagentCreateTool(
                    agentDefinitionRepository,
                    agentRunRepository,
                    settingsStore,
                    invocationContext,
                )
            )
            tools.add(
                com.clma.app.subagent.subagentUpdateTool(
                    agentDefinitionRepository,
                    agentRunRepository,
                    settingsStore,
                    invocationContext,
                )
            )
            tools.add(
                com.clma.app.subagent.subagentDeleteTool(
                    agentDefinitionRepository,
                    agentRunRepository,
                    invocationContext,
                )
            )
            tools.add(com.clma.app.subagent.subagentGetTool(subAgentRegistry, invocationContext))
            tools.add(com.clma.app.subagent.subagentCancelTool(subAgentRegistry, invocationContext))
        }
        if (options.contains(LocalToolOption.CostGuards)) {
            tools.add(com.clma.app.costguards.checkTokenUsageTool(settingsStore, conversationRepo, invocationContext.callerAssistantId))
        }
        if (options.contains(LocalToolOption.SkillImport)) {
            tools.add(com.clma.app.skills.skillInstallFromUrlTool(skillUrlImporter, settingsStore, skillManager))
            tools.add(com.clma.app.skills.skillInstallFromTextTool(skillUrlImporter, settingsStore, skillManager))
        }
        if (options.contains(LocalToolOption.JsSkills)) {
            tools.add(com.clma.app.skills.js.runJsTool(
                context, skillManager, jsSkillRunner, skillSecretsStore,
            ))
        }
        if (options.contains(LocalToolOption.SystemIntents)) {
            tools.add(com.clma.app.data.ai.tools.local.createCalendarEventTool(context, invocationContext, interactiveToolStreamer))
            tools.add(com.clma.app.data.ai.tools.local.createContactTool(context, invocationContext, interactiveToolStreamer))
            tools.add(com.clma.app.data.ai.tools.local.sendEmailIntentTool(context, invocationContext, interactiveToolStreamer))
            tools.add(com.clma.app.data.ai.tools.local.sendSmsIntentTool(context, invocationContext, interactiveToolStreamer))
            tools.add(com.clma.app.data.ai.tools.local.openWifiSettingsTool(context, invocationContext, interactiveToolStreamer))
            tools.add(com.clma.app.data.ai.tools.local.showLocationOnMapTool(context, invocationContext, interactiveToolStreamer))
        }
        if (options.contains(LocalToolOption.Workflows)) {
            // workflow_create persists the authoringAssistantId from [context] so the
            // engine can resolve the right tool surface at fire time (not "any assistant
            // with the Workflows toggle on", which is non-deterministic across UI reorder).
            tools.add(com.clma.app.workflow.tools.workflowCreateTool(
                workflowRepository,
                knownToolNamesProvider = { tools.map { it.name } },
                callerContext = invocationContext.copy(callerAssistantId = callerId),
                scope = scope,
            ))
            tools.add(com.clma.app.workflow.tools.workflowListTool(workflowRepository, scope))
            tools.add(com.clma.app.workflow.tools.workflowGetTool(workflowRepository, scope))
            tools.add(com.clma.app.workflow.tools.workflowUpdateTool(
                workflowRepository,
                knownToolNamesProvider = { tools.map { it.name } },
                callerContext = invocationContext.copy(callerAssistantId = callerId),
                scope = scope,
            ))
            tools.add(com.clma.app.workflow.tools.workflowDeleteTool(workflowRepository, scope))
            tools.add(com.clma.app.workflow.tools.workflowSetEnabledTool(workflowRepository, scope))
            tools.add(com.clma.app.workflow.tools.workflowRunTool(workflowEngine, workflowRepository, scope))
        }
        if (options.contains(LocalToolOption.Browser)) {
            // Per-tool registration. The user can grant only the tools they trust — read
            // tools default ON, write tools default OFF (see BrowserToolDefaults.DEFAULT_ENABLED).
            // snapshotBlocking() reads DataStore once; steady-state cost is microseconds because
            // DataStore caches the latest Preferences instance after the first decode.
            val browserPrefs = browserPreferences.snapshotBlocking()
            com.clma.app.browser.BrowserToolDefaults.TOGGLEABLE_TOOLS.forEach { name ->
                if (browserPrefs[name] == true) {
                    com.clma.app.data.ai.tools.local.scopedBrowserTool(
                        name = name,
                        context = context,
                        settings = settingsStore,
                        vault = agentSecretsStore,
                        // Pass 3: thread the caller context so browser_open can pick the
                        // foreground vs headless mode by reading HeadlessConversations.
                        invocationContext = invocationContext,
                    )?.let { tools.add(it) }
                }
            }
        }
        // web_fetch/web_extract are always-on unless disabled in Search settings, no
        // per-assistant toggle. They are in [LocalToolFilter.UNGROUPED_TOOL_NAMES]: a
        // per-group inventory must not present them as that group's tools.
        if (settingsStore.settingsFlow.value.enableWebFetchTools) {
            tools.add(webFetchTool(okHttpClient))
            tools.add(webExtractTool(okHttpClient))
        }
        // Phase 25 — Phase 3 second cut + ExternalStorage + Archive.
        if (options.contains(LocalToolOption.SmsSend)) {
            tools.add(com.clma.app.data.ai.tools.local.smsSendTool(context))
        }
        if (options.contains(LocalToolOption.Wallpaper)) {
            tools.add(com.clma.app.data.ai.tools.local.setWallpaperTool(context))
        }
        if (options.contains(LocalToolOption.Keystore)) {
            tools.add(com.clma.app.data.ai.tools.local.keystoreGenerateKeyTool())
            tools.add(com.clma.app.data.ai.tools.local.keystoreSignTool())
            tools.add(com.clma.app.data.ai.tools.local.keystoreVerifyTool())
            tools.add(com.clma.app.data.ai.tools.local.keystoreEncryptTool())
            tools.add(com.clma.app.data.ai.tools.local.keystoreDecryptTool())
            tools.add(com.clma.app.data.ai.tools.local.keystoreDeleteKeyTool())
            tools.add(com.clma.app.data.ai.tools.local.keystoreListKeysTool())
        }
        if (options.contains(LocalToolOption.Nfc)) {
            tools.add(com.clma.app.data.ai.tools.local.nfcReadTagTool(context, nfcResultBuffer, invocationContext))
            tools.add(com.clma.app.data.ai.tools.local.nfcWriteTagTool(context, nfcResultBuffer, invocationContext))
        }
        if (options.contains(LocalToolOption.ExternalStorage)) {
            tools.add(com.clma.app.data.ai.tools.local.listStorageVolumesTool(context))
            tools.add(com.clma.app.data.ai.tools.local.listGrantedDirectoriesTool(context, storageVolumeGrantStore))
            tools.add(com.clma.app.data.ai.tools.local.grantDirectoryAccessTool(
                context, storageVolumeGrantStore, safPickerResultBuffer, invocationContext,
            ))
        }
        if (options.contains(LocalToolOption.Archive)) {
            tools.add(com.clma.app.data.ai.tools.local.zipFilesTool(context))
            tools.add(com.clma.app.data.ai.tools.local.unzipFileTool(context))
            tools.add(com.clma.app.data.ai.tools.local.listZipContentsTool(context))
        }
        if (options.contains(LocalToolOption.KeyboardControl)) {
            // Drives the active text field through the co-signed agent-keyboard IME.
            // Write tools are approval-gated via ToolApprovalDefaults; the two read tools
            // (keyboard_read_field, keyboard_editor_info) are not.
            tools.add(keyboardTypeTool(keyboardApiClient))
            tools.add(keyboardReadFieldTool(keyboardApiClient))
            tools.add(keyboardPressKeyTool(keyboardApiClient))
            tools.add(keyboardDeleteTool(keyboardApiClient))
            tools.add(keyboardClearTool(keyboardApiClient))
            tools.add(keyboardEditorInfoTool(keyboardApiClient))
            tools.add(keyboardSetCursorTool(keyboardApiClient))
            tools.add(keyboardSelectRangeTool(keyboardApiClient))
        }
        if (options.contains(LocalToolOption.ImageGeneration)) {
            // P2-33 image generation tools
            tools.add(
                generateImageTool(
                    settingsStore = settingsStore,
                    imageBackupId = { settings ->
                        invocationContext.callerAssistantId
                            ?.takeIf { id -> settings.assistants.any { it.isBot && it.id.toString() == id } }
                            ?.let { botProfileStore.profile(it).imageBackupModelId }
                    },
                    providerManager = providerManager,
                    filesManager = filesManager,
                    genMediaRepository = genMediaRepository,
                    modelCanSeeImages = invocationContext.modelCanSeeImages,
                )
            )
            tools.add(
                editImageTool(
                    settingsStore = settingsStore,
                    providerManager = providerManager,
                    filesManager = filesManager,
                    genMediaRepository = genMediaRepository,
                    modelCanSeeImages = invocationContext.modelCanSeeImages,
                )
            )
        }
        if (options.contains(LocalToolOption.VideoGeneration)) {
            // P2-33b video generation tool
            tools.add(
                generateVideoTool(
                    settingsStore = settingsStore,
                    providerManager = providerManager,
                    filesManager = filesManager,
                    genMediaRepository = genMediaRepository,
                    modelCanSeeVideos = invocationContext.modelCanSeeVideos,
                )
            )
        }
        if (options.contains(LocalToolOption.ModelControl)) {
            // P2-37 — the model roster. The read side is free (settings → text); the three
            // writes are in the recommended blacklist set (ToolApprovalDefaults.DANGEROUS_TOOLS)
            // and are refused outright in a headless run via
            // HeadlessToolApprovalPolicy.MODEL_WRITE_TOOL_NAMES.
            tools.add(com.clma.app.data.ai.model.modelListTool(settingsStore))
            tools.add(com.clma.app.data.ai.model.modelAddTool(settingsStore, agentRunRepository))
            tools.add(com.clma.app.data.ai.model.modelUpdateTool(settingsStore, agentRunRepository))
            tools.add(com.clma.app.data.ai.model.modelDeleteTool(settingsStore, agentRunRepository))
        }
        if (options.contains(LocalToolOption.GitHub)) {
            tools.addAll(com.clma.app.connectors.gitHubTools(gitHubConnector, invocationContext))
            tools.add(com.clma.app.connectors.connectorsListTool(gitHubConnector, invocationContext))
        }
        // Blacklist era: every tool is routed through the runtime approval decision
        // (ChatService.isToolAutoApproved → ToolApprovalPolicy), so `needsApproval` is true
        // for every tool — nothing may bypass the decision. Whether a tool actually asks is
        // decided there, from the user's blacklist plus the non-waivable floor; the default
        // (empty blacklist) is that nothing asks.
        //
        // `ask_user` / `request_secret` are human-input requests rather than capabilities:
        // they keep their own needsApproval and pause on dedicated cards.
        // P2-02 - drop the names the assistant opted out of, IN PLACE: workflow_create was
        // built above with a knownToolNamesProvider closure over this very list, so it must
        // not advertise a tool that is no longer on the surface. An empty set mutates nothing.
        val unavailable = if (filterUnavailable) InstanceRuntimeSnapshot.capture(
            context = context,
            checkTermux = LocalToolOption.Termux in options,
            checkShizuku = LocalToolOption.Shizuku in options || LocalToolOption.VirtualDisplay in options,
        ).unavailableToolNames() else emptySet()
        LocalToolFilter.removeDisabled(tools, LocalToolFilter.applicableDisabledNames(disabledToolNames) + unavailable)

        return tools.map { t ->
            val withApproval = if (
                t.name == ToolApprovalPolicy.ASK_USER_TOOL_NAME ||
                t.name == REQUEST_SECRET_TOOL_NAME
            ) {
                t
            } else {
                t.copy(needsApproval = { true })
            }
            addHumanErrorEnvelopes(appendTopToolExample(withApproval))
        }
    }

    companion object {
        /**
         * Tools that are always registered but deliberately withheld from the per-assistant
         * individual-tool list. There is nothing to toggle here: app updates are built-in,
         * and `web_fetch` / `web_extract` are the Search-settings switch. Same set the
         * palette drops, so a group row and a palette row cannot disagree.
         */
        val HIDDEN_TOOL_NAMES: Set<String> = LocalToolFilter.UNGROUPED_TOOL_NAMES
    }
}
