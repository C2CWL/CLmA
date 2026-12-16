package com.clma.tts.provider

import android.content.Context
import com.clma.tts.model.AudioChunk
import com.clma.tts.model.TTSRequest
import kotlinx.coroutines.flow.Flow

/** Turns text into audio for one vendor, configured by a [TTSProviderSetting] subtype. */
interface TTSProvider<T : TTSProviderSetting> {
    fun generateSpeech(
        context: Context,
        providerSetting: T,
        request: TTSRequest,
    ): Flow<AudioChunk>
}
