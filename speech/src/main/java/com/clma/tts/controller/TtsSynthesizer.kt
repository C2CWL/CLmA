package com.clma.tts.controller

import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSRequest
import com.clma.tts.model.TTSResponse
import com.clma.tts.provider.TTSManager
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.fold
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Synthesizes one chunk on the IO dispatcher and joins the vendor's streamed slices into a clip. */
class TtsSynthesizer(private val ttsManager: TTSManager) {
    suspend fun synthesize(setting: TTSProviderSetting, chunk: TtsChunk): TTSResponse =
        withContext(Dispatchers.IO) {
            val joined = ttsManager.generateSpeech(setting, TTSRequest(text = chunk.text))
                .fold(ClipBuilder()) { builder, slice ->
                    builder.format = builder.format ?: slice.format
                    builder.sampleRate = builder.sampleRate ?: slice.sampleRate
                    builder.bytes.write(slice.data)
                    builder
                }
            TTSResponse(
                audioData = joined.bytes.toByteArray(),
                format = joined.format ?: AudioFormat.MP3,
                sampleRate = joined.sampleRate,
            )
        }

    /** First non-null format / sample rate win; MP3 is assumed when nothing arrived. */
    private class ClipBuilder {
        var format: AudioFormat? = null
        var sampleRate: Int? = null
        val bytes = ByteArrayOutputStream()
    }
}
