package com.clma.asr

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive

/**
 * 16-bit mono PCM from the voice-communication microphone source (the one with echo cancelling).
 * Callers must hold RECORD_AUDIO before calling [record].
 */
internal class MicrophoneCapture(private val sampleRate: Int) {
    @Volatile
    private var recorder: AudioRecord? = null

    val minBufferBytes: Int
        get() = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)

    /**
     * Records until the calling coroutine is cancelled, handing each read of up to [frameBytes]
     * bytes to [onFrame] (the buffer is reused between calls). A negative read result throws.
     * The recorder is always stopped and released on exit.
     */
    @SuppressLint("MissingPermission")
    suspend fun record(frameBytes: Int, onFrame: (buffer: ByteArray, length: Int) -> Unit) {
        val mic = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            frameBytes * 2,
        )
        recorder = mic
        try {
            currentCoroutineContext().ensureActive()
            mic.startRecording()
            val buffer = ByteArray(frameBytes)
            while (currentCoroutineContext().isActive) {
                val length = mic.read(buffer, 0, buffer.size)
                if (length < 0) throw IllegalStateException("AudioRecord read error: $length")
                if (length > 0) onFrame(buffer, length)
            }
        } finally {
            runCatching { mic.stop() }
            runCatching { mic.release() }
            if (recorder === mic) recorder = null
        }
    }

    /** Stops the current recorder so a blocked read returns; the record loop then winds down. */
    fun halt() {
        runCatching { recorder?.stop() }
    }

    /** Stops and frees the current recorder right away. */
    fun release() {
        val mic = recorder ?: return
        recorder = null
        runCatching { mic.stop() }
        runCatching { mic.release() }
    }
}

/** Adds the level of a fresh audio frame to the state's level history. */
internal fun MutableStateFlow<ASRState>.pushLevel(buffer: ByteArray, length: Int) {
    val level = calculateRmsAmplitude(buffer, length)
    update { it.copy(amplitudes = it.amplitudes.appendAmplitude(level)) }
}
