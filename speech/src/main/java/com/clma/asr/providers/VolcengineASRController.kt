package com.clma.asr.providers

import android.content.Context
import android.util.Log
import com.clma.asr.ASRController
import com.clma.asr.ASRProviderSetting
import com.clma.asr.ASRState
import com.clma.asr.ASRStatus
import com.clma.asr.MicrophoneCapture
import com.clma.asr.VOLCENGINE_ASR_WEBSOCKET_URL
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
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import kotlin.uuid.Uuid

private const val LOG_TAG = "VolcengineASR"
private const val RATE = 16000
private const val FRAME_MS = 200
private const val FINAL_RESULT_TIMEOUT_MS = 10_000L
private const val RETIRED_ENDPOINT = "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel"

/**
 * Volcengine streaming dictation / voice mode. All socket callbacks hop onto the main thread and
 * are ignored once their socket is no longer the current one. Stopping sends the final empty
 * audio frame only after the capture loop has fully ended, then waits up to 10 s for the last result.
 */
class VolcengineASRController(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val provider: ASRProviderSetting.Volcengine,
) : ASRController {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mic = MicrophoneCapture(RATE)

    private val _state = MutableStateFlow(ASRState(isAvailable = true))
    override val state: StateFlow<ASRState> = _state.asStateFlow()

    private var socket: WebSocket? = null
    private var capture: Job? = null
    private var finishing: Job? = null
    private var listener: ((String) -> Unit)? = null

    override fun start(onTranscriptChange: (String) -> Unit) {
        if (state.value.isRecording) return
        if (provider.websocketUrl.trim().trimEnd('/') == RETIRED_ENDPOINT) {
            fail("The Volcengine ASR endpoint is outdated. Change the WebSocket URL to $VOLCENGINE_ASR_WEBSOCKET_URL in settings.")
            return
        }
        if (!context.canRecordAudio()) {
            fail(MIC_PERMISSION_MESSAGE)
            return
        }
        listener = onTranscriptChange
        _state.value = ASRState(status = ASRStatus.Connecting, isAvailable = true)

        val handshake = Request.Builder()
            .url(provider.websocketUrl)
            .addHeader("X-Api-Key", provider.apiKey)
            .addHeader("X-Api-Resource-Id", provider.resourceId)
            .addHeader("X-Api-Request-Id", Uuid.random().toString())
            .build()
        socket = httpClient.newWebSocket(handshake, Events())
    }

    private inner class Events : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            main.launch {
                if (socket !== webSocket || state.value.status != ASRStatus.Connecting) {
                    webSocket.cancel()
                    return@launch
                }
                if (!webSocket.send(VolcengineASRProtocol.initialFrame(provider).toByteString())) {
                    fail("Failed to initialize ASR session")
                    return@launch
                }
                _state.update { it.copy(status = ASRStatus.Listening, errorMessage = null) }
                startCapture(webSocket)
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            main.launch { if (socket === webSocket) onServerFrame(webSocket, bytes.toByteArray()) }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            main.launch {
                if (socket !== webSocket) return@launch
                Log.e(LOG_TAG, "websocket failed", t)
                fail(t.message ?: "ASR websocket failed")
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            main.launch {
                if (socket !== webSocket) return@launch
                socket = null
                finishing?.cancel()
                pauseCapture()
                _state.update { it.copy(status = ASRStatus.Idle) }
            }
        }
    }

    override fun pauseCapture() {
        capture?.cancel()
        mic.halt()
    }

    override fun stop() {
        if (state.value.status == ASRStatus.Stopping) return
        val wasListening = state.value.status == ASRStatus.Listening
        val running = capture
        val current = socket
        pauseCapture()
        if (current == null) {
            _state.update { it.copy(status = ASRStatus.Idle) }
            return
        }
        _state.update { it.copy(status = ASRStatus.Stopping) }
        finishing?.cancel()
        finishing = main.launch {
            running?.join()
            if (socket !== current) return@launch
            if (!wasListening) {
                socket = null
                current.cancel()
                _state.update { it.copy(status = ASRStatus.Idle) }
                return@launch
            }
            if (!current.send(VolcengineASRProtocol.audioFrame(ByteArray(0), last = true).toByteString())) {
                fail("Failed to finish ASR session")
                return@launch
            }
            delay(FINAL_RESULT_TIMEOUT_MS)
            if (socket === current) fail("Timed out waiting for final ASR result")
        }
    }

    override fun dispose() {
        pauseCapture()
        finishing?.cancel()
        val current = socket
        socket = null
        current?.cancel()
        main.cancel()
    }

    /** Applies one server frame; any decoding problem ends the session with an error. */
    private fun onServerFrame(current: WebSocket, data: ByteArray) {
        try {
            val reply = VolcengineASRProtocol.decode(data)
            val error = reply.error
            if (error != null) {
                fail(error)
                return
            }
            val text = (reply.result?.get("text") as? JsonPrimitive)?.contentOrNull
            _state.update {
                it.copy(
                    transcript = text ?: it.transcript,
                    voiceTurn = VolcengineASRProtocol.voiceTurn(it.voiceTurn, reply.result),
                )
            }
            if (text != null) listener?.invoke(text)
            if (reply.isLast) {
                finishing?.cancel()
                pauseCapture()
                current.close(1000, "recognition finished")
            }
        } catch (e: Exception) {
            Log.w(LOG_TAG, "undecodable ASR frame", e)
            fail(e.message ?: "Invalid ASR response")
        }
    }

    private fun startCapture(current: WebSocket) {
        capture?.cancel()
        capture = main.launch(Dispatchers.IO) {
            val frameBytes = (RATE * 2 * FRAME_MS / 1000).coerceAtLeast(mic.minBufferBytes)
            try {
                mic.record(frameBytes) { buffer, length ->
                    _state.pushLevel(buffer, length)
                    if (current.queueSize() < SEND_QUEUE_LIMIT_BYTES) {
                        current.send(VolcengineASRProtocol.audioFrame(buffer.copyOf(length)).toByteString())
                    } else {
                        Log.w(LOG_TAG, "send queue full, dropping audio frame")
                    }
                }
            } catch (e: Exception) {
                if (isActive) main.launch {
                    if (socket === current) fail(e.message ?: "Audio recording failed")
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
}
