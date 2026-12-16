package com.clma.asr.providers

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.clma.asr.ASRState
import com.clma.asr.ASRStatus
import com.clma.asr.MicrophoneCapture
import com.clma.asr.pushLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.Collections

/** Upload ceiling per piece: vendors cap a request near 7.5 MB of raw audio, so cut at 6 MB. */
internal const val MAX_SEGMENT_BYTES = 6 * 1024 * 1024

/**
 * Collects microphone PCM and says when it is time to upload: once [maxBytes] is reached, or
 * when [segmentMs] (> 0) has passed since the piece started. [drain] hands over the piece and
 * starts a new one.
 */
internal class SegmentBuffer(
    private val segmentMs: Long,
    private val maxBytes: Int = MAX_SEGMENT_BYTES,
    private val clock: () -> Long,
) {
    private var pending = ByteArrayOutputStream()
    private var startedAt = clock()

    @Synchronized
    fun reset() {
        pending = ByteArrayOutputStream()
        startedAt = clock()
    }

    /** Adds audio; true when the piece should be uploaded now. */
    @Synchronized
    fun append(source: ByteArray, length: Int): Boolean {
        pending.write(source, 0, length)
        if (pending.size() >= maxBytes) return true
        return segmentMs > 0 && clock() - startedAt >= segmentMs
    }

    /** The collected piece (null when empty); collecting restarts from zero. */
    @Synchronized
    fun drain(): ByteArray? {
        if (pending.size() == 0) return null
        val piece = pending.toByteArray()
        reset()
        return piece
    }
}

/**
 * Recognition for engines that only offer one-shot HTTP requests: audio is recorded continuously
 * and uploaded in pieces; recognised texts are joined with spaces. Only one upload runs at a time
 * so results stay in order. stop() uploads the remainder and then goes Idle.
 */
internal class SegmentedRecognizer(
    private val context: Context,
    private val sampleRate: Int,
    segmentDurationSec: Int,
    private val engineLabel: String,
    private val logTag: String,
    private val recognize: suspend (pcm: ByteArray) -> String,
) {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mic = MicrophoneCapture(sampleRate)
    private val buffer = SegmentBuffer(segmentDurationSec.coerceAtLeast(0) * 1000L) { SystemClock.elapsedRealtime() }
    private val texts = Collections.synchronizedList(mutableListOf<String>())

    private val _state = MutableStateFlow(ASRState(isAvailable = true))
    val state: StateFlow<ASRState> = _state.asStateFlow()

    private var capture: Job? = null
    private var upload: Job? = null
    private var listener: ((String) -> Unit)? = null

    fun start(onTranscriptChange: (String) -> Unit) {
        if (state.value.isRecording) return
        if (!context.canRecordAudio()) {
            fail(MIC_PERMISSION_MESSAGE)
            return
        }
        listener = onTranscriptChange
        buffer.reset()
        texts.clear()
        upload = null
        // No connection phase: listening starts immediately.
        _state.value = ASRState(status = ASRStatus.Listening, isAvailable = true)
        startCapture()
    }

    fun stop() {
        capture?.cancel()
        releaseMic()
        _state.update { it.copy(status = ASRStatus.Stopping) }
        main.launch(Dispatchers.IO) {
            try {
                upload?.join()
                uploadPending()
            } catch (e: Exception) {
                Log.e(logTag, "final upload failed", e)
                fail(e.message ?: "$engineLabel final flush failed")
            } finally {
                _state.update { it.copy(status = ASRStatus.Idle) }
            }
        }
    }

    fun dispose() {
        capture?.cancel()
        upload?.cancel()
        releaseMic()
        main.cancel()
    }

    private fun startCapture() {
        capture?.cancel()
        capture = main.launch(Dispatchers.IO) {
            val frameBytes = mic.minBufferBytes.coerceAtLeast(sampleRate / 10 * 2).coerceAtLeast(4096)
            try {
                mic.record(frameBytes) { frame, length ->
                    _state.pushLevel(frame, length)
                    if (buffer.append(frame, length)) uploadInBackground()
                }
            } catch (e: Exception) {
                if (isActive) {
                    Log.e(logTag, "audio recording failed", e)
                    fail(e.message ?: "Audio recording failed")
                }
            } finally {
                releaseMic()
            }
        }
    }

    private fun uploadInBackground() {
        if (upload?.isActive == true) return
        upload = main.launch(Dispatchers.IO) {
            runCatching { uploadPending() }.onFailure { Log.e(logTag, "segment upload failed", it) }
        }
    }

    private suspend fun uploadPending() {
        val pcm = buffer.drain() ?: return
        val text = recognize(pcm).trim()
        if (text.isEmpty()) return
        texts += text
        val transcript = texts.filter { it.isNotBlank() }.joinToString(" ")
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
