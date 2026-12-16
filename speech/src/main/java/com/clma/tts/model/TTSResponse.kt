package com.clma.tts.model

import kotlinx.serialization.Serializable
import java.util.Objects

/** A fully synthesized clip. Equality compares the audio bytes by content. */
@Serializable
data class TTSResponse(
    val audioData: ByteArray,
    val format: AudioFormat,
    val sampleRate: Int? = null,
    val duration: Float? = null,
    val metadata: Map<String, String> = emptyMap(),
) {
    override fun equals(other: Any?): Boolean = other is TTSResponse &&
        format == other.format &&
        sampleRate == other.sampleRate &&
        duration == other.duration &&
        metadata == other.metadata &&
        audioData.contentEquals(other.audioData)

    override fun hashCode(): Int =
        Objects.hash(audioData.contentHashCode(), format, sampleRate, duration, metadata)
}

/** A slice of audio streamed by a vendor; [isLast] marks the final slice. */
@Serializable
data class AudioChunk(
    val data: ByteArray,
    val format: AudioFormat,
    val sampleRate: Int? = null,
    val isLast: Boolean = false,
    val metadata: Map<String, String> = emptyMap(),
) {
    override fun equals(other: Any?): Boolean = other is AudioChunk &&
        format == other.format &&
        sampleRate == other.sampleRate &&
        isLast == other.isLast &&
        metadata == other.metadata &&
        data.contentEquals(other.data)

    override fun hashCode(): Int =
        Objects.hash(data.contentHashCode(), format, sampleRate, isLast, metadata)
}
