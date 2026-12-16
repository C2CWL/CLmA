package com.clma.tts.provider.providers

import android.content.Context
import com.clma.tts.model.AudioChunk
import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSRequest
import com.clma.tts.provider.TTSProvider
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request

/** xAI's /tts endpoint, which answers with MP3. */
class XAITTSProvider : TTSProvider<TTSProviderSetting.XAI> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.XAI,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val clip = downloadClip(xaiSpeechCall(providerSetting, request.text), "xAI TTS", "XAITTS")
        emit(AudioChunk(data = clip, format = AudioFormat.MP3, isLast = true))
    }
}

internal fun xaiSpeechCall(setting: TTSProviderSetting.XAI, text: String): Request = postJson(
    url = "${setting.baseUrl}/tts",
    payload = buildJsonObject {
        put("text", text)
        put("voice_id", setting.voiceId)
        put("language", setting.language)
    },
    bearer(setting.apiKey),
)
