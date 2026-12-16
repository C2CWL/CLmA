package com.clma.asr.providers

import android.content.Context
import android.util.Log
import com.clma.asr.ASRController
import com.clma.asr.ASRProviderSetting
import com.clma.asr.ASRState
import com.clma.asr.ASRStatus
import com.clma.asr.MicrophoneCapture
import com.clma.asr.pushLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.add
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import kotlin.uuid.Uuid

private const val LOG_TAG = "DashScopeStreamingASR"
private const val FINISH_WAIT_MS = 10_000L

/**
 * Alibaba Bailian streaming ASR on its task protocol: JSON text commands (run-task,
 * finish-task), raw PCM binary audio frames, and task-started / result-generated /
 * task-finished / task-failed events. Audio only flows after task-started.
 */
class DashScopeStreamingASRController(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val provider: ASRProviderSetting.DashScopeStreaming,
) : ASRController {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mic = MicrophoneCapture(provider.sampleRate)
    private val book = RealtimeTranscriptBook()
    private val taskId = Uuid.random().toString()

    private val _state = MutableStateFlow(ASRState(isAvailable = true))
    override val state: StateFlow<ASRState> = _state.asStateFlow()

    private var socket: WebSocket? = null
    private var capture: Job? = null
    private var finishing: Job? = null
    private var listener: ((String) -> Unit)? = null

    override fun start(onTranscriptChange: (String) -> Unit) {
        if (state.value.isRecording) return
        if (provider.apiKey.isBlank()) {
            fail("DashScope API Key is required")
            return
        }
        if (!context.canRecordAudio()) {
            fail(MIC_PERMISSION_MESSAGE)
            return
        }
        listener = onTranscriptChange
        book.reset()
        _state.value = ASRState(status = ASRStatus.Connecting, isAvailable = true)

        val handshake = Request.Builder()
            .url(provider.websocketUrl.trim().trimEnd('/'))
            .addHeader("Authorization", "Bearer ${provider.apiKey.trim()}")
            .addHeader("X-DashScope-DataInspection", "disable")
            .build()
        socket = httpClient.newWebSocket(handshake, Events())
    }

    private inner class Events : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (socket !== webSocket || state.value.status != ASRStatus.Connecting) {
                webSocket.close(1000, "cancelled")
                return
            }
            if (!webSocket.send(funAsrRunTask(provider, taskId).toString())) {
                fail("Failed to initialize ASR session")
                return
            }
            _state.update { it.copy(status = ASRStatus.Listening, errorMessage = null) }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (socket === webSocket) onServerEvent(webSocket, text)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val http = response?.let { " (HTTP ${it.code} ${it.message})" }.orEmpty()
            Log.e(LOG_TAG, "websocket failed$http", t)
            if (socket !== webSocket) return
            endSocketBookkeeping()
            fail(t.message ?: "ASR websocket failed")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            Log.d(LOG_TAG, "websocket closed: code=$code, reason=$reason")
            if (socket !== webSocket) return
            endSocketBookkeeping()
            _state.update { it.copy(status = ASRStatus.Idle, errorMessage = null) }
        }
    }

    private fun endSocketBookkeeping() {
        finishing?.cancel()
        finishing = null
        socket = null
        releaseMic()
    }

    override fun pauseCapture() {
        capture?.cancel()
        mic.halt()
    }

    override fun stop() {
        val wasListening = state.value.status == ASRStatus.Listening
        val running = capture
        val current = socket
        if (current == null && running == null) {
            releaseMic()
            _state.update { it.copy(status = ASRStatus.Idle) }
            return
        }
        _state.update { it.copy(status = ASRStatus.Stopping) }
        running?.cancel()
        mic.halt()

        finishing?.cancel()
        finishing = main.launch {
            running?.join()
            releaseMic()
            if (current == null) {
                _state.update { it.copy(status = ASRStatus.Idle) }
                return@launch
            }
            if (socket !== current) return@launch
            if (!wasListening || !current.send(funAsrFinishTask(taskId).toString())) {
                if (wasListening) Log.w(LOG_TAG, "could not send finish-task; closing")
                current.cancel()
                socket = null
                _state.update { it.copy(status = ASRStatus.Idle) }
                return@launch
            }
            delay(FINISH_WAIT_MS)
            if (socket === current) {
                Log.w(LOG_TAG, "no task-finished in time; closing")
                current.close(1000, "task finish timeout")
                socket = null
                _state.update { it.copy(status = ASRStatus.Idle) }
            }
        }
    }

    override fun dispose() {
        capture?.cancel()
        releaseMic()
        finishing?.cancel()
        finishing = null
        socket?.cancel()
        socket = null
        main.cancel()
    }

    private fun onServerEvent(current: WebSocket, frame: String) {
        when (val event = parseFunAsrEvent(frame)) {
            null -> Log.w(LOG_TAG, "unparseable ASR event")
            FunAsrEvent.Started -> if (socket === current && capture == null) startCapture(current)
            is FunAsrEvent.Sentence -> {
                val key = event.id.toString()
                val transcript = when {
                    event.final -> book.complete(key, event.text.takeIf { it.isNotBlank() }.orEmpty())
                    event.text.isNotEmpty() -> book.setDraft(key, event.text)
                    else -> return
                }
                publish(transcript)
            }
            FunAsrEvent.Finished -> {
                finishing?.cancel()
                finishing = null
                pauseCapture()
                current.close(1000, "recognition finished")
            }
            is FunAsrEvent.Failed -> {
                Log.e(LOG_TAG, "task failed: ${event.message}")
                fail(event.message)
            }
            FunAsrEvent.Ignored -> Unit
        }
    }

    private fun publish(transcript: String) {
        _state.update { it.copy(transcript = transcript, errorMessage = null) }
        main.launch { listener?.invoke(transcript) }
    }

    private fun startCapture(current: WebSocket) {
        capture?.cancel()
        capture = main.launch(Dispatchers.IO) {
            val rate = provider.sampleRate
            val frameBytes = mic.minBufferBytes.coerceAtLeast(rate / 10 * 2).coerceAtLeast(4096)
            try {
                mic.record(frameBytes) { buffer, length ->
                    _state.pushLevel(buffer, length)
                    if (current.queueSize() < SEND_QUEUE_LIMIT_BYTES) {
                        current.send(buffer.toByteString(0, length))
                    } else {
                        Log.w(LOG_TAG, "send queue full, dropping audio frame")
                    }
                }
            } catch (e: Exception) {
                if (isActive) {
                    Log.e(LOG_TAG, "audio recording failed", e)
                    main.launch { if (socket === current) fail(e.message ?: "Audio recording failed") }
                }
            }
        }
    }

    private fun fail(message: String) {
        pauseCapture()
        finishing?.cancel()
        val current = socket
        socket = null
        current?.cancel()
        _state.update { it.copy(status = ASRStatus.Error, errorMessage = message) }
    }

    private fun releaseMic() {
        capture = null
        mic.release()
    }
}

/** Server events of the task protocol that the controller reacts to. */
internal sealed interface FunAsrEvent {
    data object Started : FunAsrEvent
    /** A recognised sentence; [final] means the sentence will not change any more. */
    data class Sentence(val id: Int, val text: String, val final: Boolean) : FunAsrEvent
    data object Finished : FunAsrEvent
    data class Failed(val message: String) : FunAsrEvent
    /** Heartbeats, events without a header/sentence, and unknown event names. */
    data object Ignored : FunAsrEvent
}

/** Null when [frame] is not a JSON object. */
internal fun parseFunAsrEvent(frame: String): FunAsrEvent? {
    val root = runCatching { Json.parseToJsonElement(frame) as? JsonObject }.getOrNull() ?: return null
    val header = root["header"] as? JsonObject ?: return FunAsrEvent.Ignored
    fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
    fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
    return when (header.str("event")) {
        "task-started" -> FunAsrEvent.Started
        "result-generated" -> {
            val sentence = ((root["payload"] as? JsonObject)?.get("output") as? JsonObject)
                ?.get("sentence") as? JsonObject
            when {
                sentence == null || sentence.flag("heartbeat") -> FunAsrEvent.Ignored
                else -> FunAsrEvent.Sentence(
                    id = (sentence["sentence_id"] as? JsonPrimitive)?.intOrNull ?: 0,
                    text = sentence.str("text"),
                    final = sentence.flag("sentence_end"),
                )
            }
        }
        "task-finished" -> FunAsrEvent.Finished
        "task-failed" -> FunAsrEvent.Failed(
            header.str("error_message").ifBlank { header.str("error_code").ifBlank { "ASR task failed" } }
        )
        else -> FunAsrEvent.Ignored
    }
}

/** run-task: duplex streaming recognition of raw PCM; optional language hint and dialect keeping. */
internal fun funAsrRunTask(setting: ASRProviderSetting.DashScopeStreaming, taskId: String): JsonObject = buildJsonObject {
    putJsonObject("header") {
        put("action", "run-task")
        put("task_id", taskId)
        put("streaming", "duplex")
    }
    putJsonObject("payload") {
        put("task_group", "audio")
        put("task", "asr")
        put("function", "recognition")
        put("model", setting.model.trim())
        putJsonObject("parameters") {
            put("format", "pcm")
            put("sample_rate", setting.sampleRate)
            if (setting.language.isNotBlank()) putJsonArray("language_hints") { add(setting.language.trim()) }
            if (setting.keepDialect) put("keep_dialect", true)
        }
        putJsonObject("input") {}
    }
}

internal fun funAsrFinishTask(taskId: String): JsonObject = buildJsonObject {
    putJsonObject("header") {
        put("action", "finish-task")
        put("task_id", taskId)
        put("streaming", "duplex")
    }
    putJsonObject("payload") { putJsonObject("input") {} }
}
