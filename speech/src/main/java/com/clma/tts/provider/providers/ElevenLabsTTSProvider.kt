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
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request

/** ElevenLabs text-to-speech, requested as 44.1 kHz / 128 kbps MP3. */
class ElevenLabsTTSProvider : TTSProvider<TTSProviderSetting.ElevenLabs> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.ElevenLabs,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val clip = downloadClip(elevenLabsSpeechCall(providerSetting, request.text), "ElevenLabs TTS", "ElevenLabsTTS")
        emit(AudioChunk(data = clip, format = AudioFormat.MP3, isLast = true))
    }
}

internal fun elevenLabsSpeechCall(setting: TTSProviderSetting.ElevenLabs, text: String): Request = postJson(
    url = "${setting.baseUrl}/v1/text-to-speech/${setting.voiceId}?output_format=mp3_44100_128",
    payload = buildJsonObject {
        put("text", text)
        put("model_id", setting.model)
        putJsonObject("voice_settings") {
            put("stability", setting.stability)
            put("similarity_boost", setting.similarityBoost)
        }
    },
    "xi-api-key" to setting.apiKey,
)
