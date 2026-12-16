package com.clma.tts.model

import kotlinx.serialization.Serializable

/** One piece of text to be spoken. */
@Serializable
data class TTSRequest(val text: String)

/** Encodings a speech vendor may hand back. Constant names are part of the serialized form. */
@Serializable
enum class AudioFormat { MP3, WAV, OGG, AAC, OPUS, PCM }
