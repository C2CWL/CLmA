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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

private const val LOG_TAG = "DashScopeASR"
private const val FINISH_WAIT_MS = 10_000L

/**
 * Alibaba Bailian realtime ASR via its OpenAI-Realtime-compatible WebSocket, with server VAD.
 * stop() first lets the capture loop end, then sends session.finish and waits up to 10 s for
 * session.finished before closing.
 */
class DashScopeASRController(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val provider: ASRProviderSetting.DashScope,
) : ASRController {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mic = MicrophoneCapture(provider.sampleRate)
    private val book = RealtimeTranscriptBook()

    private val _state = MutableStateFlow(ASRState(isAvailable = true))
    override val state: StateFlow<ASRState> = _state.asStateFlow()

    private var socket: WebSocket? = null
    private var capture: Job? = null
    private var finishing: Job? = null
    private var listener: ((String) -> Unit)? = null

    override fun start(onTranscriptChange: (String) -> Unit) {
        if (state.value.isRecording) return
        if (!context.canRecordAudio()) {
            fail(MIC_PERMISSION_MESSAGE)
            return
        }
        listener = onTranscriptChange
        book.reset()
        _state.value = ASRState(status = ASRStatus.Connecting, isAvailable = true)

        val handshake = Request.Builder()
            .url(dashScopeRealtimeEndpoint(provider))
            .addHeader("Authorization", "Bearer ${provider.apiKey}")
            .build()
        socket = httpClient.newWebSocket(handshake, Events())
    }

    private inner class Events : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (socket !== webSocket || state.value.status != ASRStatus.Connecting) {
                webSocket.close(1000, "cancelled")
                return
            }
            webSocket.send(dashScopeSessionUpdate(provider).toString())
            _state.update { it.copy(status = ASRStatus.Listening, errorMessage = null) }
            startCapture(webSocket)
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
        mic.halt() // unblocks a pending read so the loop can end

        finishing?.cancel()
        finishing = main.launch {
            running?.join() // no audio frame may follow session.finish
            releaseMic()
            if (current == null) {
                _state.update { it.copy(status = ASRStatus.Idle) }
                return@launch
            }
            if (socket !== current) return@launch
            if (!wasListening || !current.send(dashScopeSessionFinish().toString())) {
                if (wasListening) Log.w(LOG_TAG, "could not send session.finish; closing")
                current.cancel()
                socket = null
                _state.update { it.copy(status = ASRStatus.Idle) }
                return@launch
            }
            delay(FINISH_WAIT_MS)
            if (socket === current) {
                Log.w(LOG_TAG, "no session.finished in time; closing")
                current.close(1000, "session finish timeout")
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

    private fun startCapture(current: WebSocket) {
        capture?.cancel()
        capture = main.launch(Dispatchers.IO) {
            val rate = provider.sampleRate
            val frameBytes = mic.minBufferBytes.coerceAtLeast(rate / 10 * 2).coerceAtLeast(4096)
            try {
                mic.record(frameBytes) { buffer, length ->
                    _state.pushLevel(buffer, length)
                    if (current.queueSize() < SEND_QUEUE_LIMIT_BYTES) {
                        current.send(realtimeAudioAppend(buffer, length, eventId = "evt_${System.currentTimeMillis()}"))
                    } else {
                        Log.w(LOG_TAG, "send queue full, dropping audio frame")
                    }
                }
            } catch (e: Exception) {
                if (isActive) {
                    Log.e(LOG_TAG, "audio recording failed", e)
                    fail(e.message ?: "Audio recording failed")
                }
            } finally {
                releaseMic()
            }
        }
    }

    private fun onServerEvent(current: WebSocket, frame: String) {
        when (val event = parseRealtimeEvent(frame)) {
            null -> Log.w(LOG_TAG, "unparseable realtime event")
            is RealtimeEvent.SpeechStarted -> _state.update { it.copy(voiceTurn = it.voiceTurn.started(event.itemId)) }
            is RealtimeEvent.SpeechStopped -> _state.update { it.copy(voiceTurn = it.voiceTurn.stopped(event.itemId)) }
            is RealtimeEvent.Delta -> if (event.text.isNotEmpty()) publish(book.addDelta(event.itemId, event.text))
            is RealtimeEvent.Preview -> if (event.text.isNotEmpty()) publish(book.setDraft(event.itemId, event.text))
            is RealtimeEvent.Completed -> {
                _state.update { it.copy(voiceTurn = it.voiceTurn.completed(event.itemId, event.transcript)) }
                publish(book.complete(event.itemId, event.transcript))
            }
            is RealtimeEvent.TranscriptionFailed -> {
                // One utterance failed: drop its draft and show the message, but keep listening.
                Log.e(LOG_TAG, "transcription failed: ${event.message}")
                publish(book.dropDraft(event.itemId))
                _state.update { it.copy(errorMessage = event.message) }
            }
            is RealtimeEvent.ServerError -> {
                Log.e(LOG_TAG, "server error: ${event.message}")
                fail(event.message)
            }
            RealtimeEvent.SessionFinished -> {
                finishing?.cancel()
                finishing = null
                current.close(1000, "session finished")
            }
            is RealtimeEvent.Other -> Log.v(LOG_TAG, "ignored event ${event.type}")
        }
    }

    private fun publish(transcript: String) {
        _state.update { it.copy(transcript = transcript, errorMessage = null) }
        main.launch { listener?.invoke(transcript) }
    }

    private fun fail(message: String) {
        _state.update { it.copy(status = ASRStatus.Error, errorMessage = message) }
    }

    private fun releaseMic() {
        capture = null
        mic.release()
    }
}

/**
 * The configured URL with any /inference path mapped to /realtime; ?model=<model> (or &model=) is
 * added unless the URL already names one.
 */
internal fun dashScopeRealtimeEndpoint(setting: ASRProviderSetting.DashScope): String {
    val url = setting.websocketUrl.trim().trimEnd('/').replace("/api-ws/v1/inference", "/api-ws/v1/realtime")
    if ("model=" in url) return url
    return url + (if ('?' in url) "&" else "?") + "model=" + setting.model
}

/** session.update: PCM at the configured rate, optional language, server VAD. */
internal fun dashScopeSessionUpdate(setting: ASRProviderSetting.DashScope): JsonObject = buildJsonObject {
    put("event_id", "evt_session_update")
    put("type", "session.update")
    putJsonObject("session") {
        put("input_audio_format", "pcm")
        put("sample_rate", setting.sampleRate)
        putJsonObject("input_audio_transcription") {
            if (setting.language.isNotBlank()) put("language", setting.language)
        }
        putJsonObject("turn_detection") {
            put("type", "server_vad")
            put("threshold", setting.vadThreshold)
            put("silence_duration_ms", setting.silenceDurationMs)
        }
    }
}

internal fun dashScopeSessionFinish(): JsonObject = buildJsonObject {
    put("event_id", "evt_session_finish_${System.currentTimeMillis()}")
    put("type", "session.finish")
}
