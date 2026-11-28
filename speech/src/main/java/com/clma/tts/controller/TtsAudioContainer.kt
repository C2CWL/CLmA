package com.clma.tts.controller

import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSResponse
import java.io.ByteArrayOutputStream

fun TTSResponse.containerAudioBytes(): ByteArray =
    if (format == AudioFormat.PCM) pcmToWav(audioData, sampleRate ?: 24000) else audioData

private fun pcmToWav(
    pcm: ByteArray,
    sampleRate: Int,
    channels: Int = 1,
    bitsPerSample: Int = 16
): ByteArray {
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val out = ByteArrayOutputStream()
    with(out) {
        write("RIFF".toByteArray())
        write(intToBytes(36 + pcm.size))
        write("WAVE".toByteArray())
        write("fmt ".toByteArray())
        write(intToBytes(16))
        write(shortToBytes(1))
        write(shortToBytes(channels.toShort()))
        write(intToBytes(sampleRate))
        write(intToBytes(byteRate))
        write(shortToBytes((channels * bitsPerSample / 8).toShort()))
        write(shortToBytes(bitsPerSample.toShort()))
        write("data".toByteArray())
        write(intToBytes(pcm.size))
        write(pcm)
    }
    return out.toByteArray()
}

private fun intToBytes(value: Int) = byteArrayOf(
    (value and 0xFF).toByte(),
    ((value shr 8) and 0xFF).toByte(),
    ((value shr 16) and 0xFF).toByte(),
    ((value shr 24) and 0xFF).toByte()
)

private fun shortToBytes(value: Short) = byteArrayOf(
    (value.toInt() and 0xFF).toByte(),
    ((value.toInt() shr 8) and 0xFF).toByte()
)
