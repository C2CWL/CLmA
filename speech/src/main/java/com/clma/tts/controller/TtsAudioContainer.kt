package com.clma.tts.controller

import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSResponse
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val WAV_HEADER_BYTES = 44
private const val DEFAULT_PCM_RATE = 24000

/**
 * Bytes a media player or file can use directly: raw PCM (16-bit mono, [TTSResponse.sampleRate]
 * or 24 kHz when unknown) is wrapped in a WAV header, every other format is returned unchanged.
 */
fun TTSResponse.containerAudioBytes(): ByteArray =
    if (format == AudioFormat.PCM) wrapPcmAsWav(audioData, sampleRate ?: DEFAULT_PCM_RATE) else audioData

internal fun wrapPcmAsWav(pcm: ByteArray, sampleRate: Int): ByteArray {
    val channels = 1
    val bitsPerSample = 16
    val blockAlign = channels * bitsPerSample / 8
    return ByteBuffer.allocate(WAV_HEADER_BYTES + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray(Charsets.US_ASCII))
        putInt(WAV_HEADER_BYTES - 8 + pcm.size)
        put("WAVE".toByteArray(Charsets.US_ASCII))
        put("fmt ".toByteArray(Charsets.US_ASCII))
        putInt(16) // PCM fmt chunk size
        putShort(1) // integer PCM
        putShort(channels.toShort())
        putInt(sampleRate)
        putInt(sampleRate * blockAlign)
        putShort(blockAlign.toShort())
        putShort(bitsPerSample.toShort())
        put("data".toByteArray(Charsets.US_ASCII))
        putInt(pcm.size)
        put(pcm)
    }.array()
}
