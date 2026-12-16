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

/** OpenAI's /audio/speech endpoint; always asks for MP3. */
class OpenAITTSProvider : TTSProvider<TTSProviderSetting.OpenAI> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.OpenAI,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val clip = downloadClip(openAISpeechCall(providerSetting, request.text), "TTS", "OpenAITTS")
        emit(AudioChunk(data = clip, format = AudioFormat.MP3, isLast = true))
    }
}

internal fun openAISpeechCall(setting: TTSProviderSetting.OpenAI, text: String): Request =
    openAICompatibleSpeechCall(setting.baseUrl, setting.apiKey, setting.model, setting.voice, text, "mp3")

/** Body shape shared by OpenAI-compatible speech endpoints (OpenAI, Groq). */
internal fun openAICompatibleSpeechCall(
    baseUrl: String,
    apiKey: String,
    model: String,
    voice: String,
    text: String,
    responseFormat: String,
): Request = postJson(
    url = "$baseUrl/audio/speech",
    payload = buildJsonObject {
        put("model", model)
        put("input", text)
        put("voice", voice)
        put("response_format", responseFormat)
    },
    bearer(apiKey),
)
