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

private const val LOG_TAG = "OpenAIRealtimeASR"
private const val CLOSE_GRACE_MS = 500L

/**
 * OpenAI Realtime transcription with server VAD. Microphone audio is streamed as base64 PCM;
 * stop() ends capture and closes the socket after a short grace period for late results.
 */
class OpenAIRealtimeASRController(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val provider: ASRProviderSetting.OpenAIRealtime,
) : ASRController {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mic = MicrophoneCapture(provider.sampleRate)
    private val book = RealtimeTranscriptBook()

    private val _state = MutableStateFlow(ASRState(isAvailable = true))
    override val state: StateFlow<ASRState> = _state.asStateFlow()

    private var socket: WebSocket? = null
    private var capture: Job? = null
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
            .url(openAIRealtimeEndpoint(provider.websocketUrl))
            .addHeader("Authorization", "Bearer ${provider.apiKey}")
            .build()
        socket = httpClient.newWebSocket(handshake, Events())
    }

    private inner class Events : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (socket !== webSocket || state.value.status != ASRStatus.Connecting) {
                webSocket.cancel()
                return
            }
            webSocket.send(openAIRealtimeSessionUpdate(provider).toString())
            _state.update { it.copy(status = ASRStatus.Listening, errorMessage = null) }
            startCapture(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (socket === webSocket) onServerEvent(text)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (socket !== webSocket) return
            Log.e(LOG_TAG, "websocket failed", t)
            releaseMic()
            fail(t.message ?: "ASR websocket failed")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (socket !== webSocket) return
            releaseMic()
            _state.update { it.copy(status = ASRStatus.Idle, errorMessage = null) }
        }
    }

    override fun pauseCapture() {
        capture?.cancel()
        mic.halt()
    }

    override fun stop() {
        capture?.cancel()
        releaseMic()
        val current = socket
        if (current == null) {
            _state.update { it.copy(status = ASRStatus.Idle) }
            return
        }
        _state.update { it.copy(status = ASRStatus.Stopping) }
        main.launch {
            delay(CLOSE_GRACE_MS)
            current.close(1000, "stop")
            if (socket === current) {
                socket = null
                _state.update { it.copy(status = ASRStatus.Idle) }
            }
        }
    }

    override fun dispose() {
        capture?.cancel()
        val current = socket
        socket = null
        current?.cancel()
        releaseMic()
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
                        current.send(realtimeAudioAppend(buffer, length))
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

    private fun onServerEvent(frame: String) {
        when (val event = parseRealtimeEvent(frame)) {
            null -> Log.w(LOG_TAG, "unparseable realtime event")
            is RealtimeEvent.SpeechStarted -> _state.update { it.copy(voiceTurn = it.voiceTurn.started(event.itemId)) }
            is RealtimeEvent.SpeechStopped -> _state.update { it.copy(voiceTurn = it.voiceTurn.stopped(event.itemId)) }
            is RealtimeEvent.Delta -> if (event.text.isNotEmpty()) publish(book.addDelta(event.itemId, event.text))
            is RealtimeEvent.Completed -> {
                _state.update { it.copy(voiceTurn = it.voiceTurn.completed(event.itemId, event.transcript)) }
                publish(book.complete(event.itemId, event.transcript))
            }
            is RealtimeEvent.TranscriptionFailed -> fail(event.message)
            is RealtimeEvent.ServerError -> fail(event.message)
            is RealtimeEvent.Preview, RealtimeEvent.SessionFinished, is RealtimeEvent.Other ->
                Log.v(LOG_TAG, "ignored event")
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
 * The URL as configured when it already says intent=transcription or names a model; otherwise
 * intent=transcription is appended (trailing slashes dropped).
 */
internal fun openAIRealtimeEndpoint(configured: String): String {
    val url = configured.trim()
    if ("intent=transcription" in url || "model=" in url) return url
    val joiner = if ('?' in url) '&' else '?'
    return url.trimEnd('/') + joiner + "intent=transcription"
}

/** session.update for a transcription session: PCM at the configured rate, near-field noise reduction, server VAD. */
internal fun openAIRealtimeSessionUpdate(setting: ASRProviderSetting.OpenAIRealtime): JsonObject = buildJsonObject {
    put("type", "session.update")
    putJsonObject("session") {
        put("type", "transcription")
        putJsonObject("audio") {
            putJsonObject("input") {
                putJsonObject("format") {
                    put("type", "audio/pcm")
                    put("rate", setting.sampleRate)
                }
                putJsonObject("transcription") {
                    put("model", setting.model)
                    if (setting.language.isNotBlank()) put("language", setting.language)
                    if (setting.prompt.isNotBlank()) put("prompt", setting.prompt)
                }
                putJsonObject("noise_reduction") { put("type", "near_field") }
                putJsonObject("turn_detection") {
                    put("type", "server_vad")
                    put("threshold", setting.vadThreshold)
                    put("prefix_padding_ms", setting.prefixPaddingMs)
                    put("silence_duration_ms", setting.silenceDurationMs)
                }
            }
        }
    }
}
