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

/**
 * StepFun /v1/audio/speech: one POST, whole clip back. Note StepFun spells its fields in
 * camelCase (responseFormat, sampleRate), unlike OpenAI's snake_case.
 */
class StepTTSProvider : TTSProvider<TTSProviderSetting.Step> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.Step,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val clip = openChecked(stepSpeechCall(providerSetting, request.text), "StepTTS", 120) { code, reason, body ->
            "Step TTS request failed: HTTP $code $reason. body=$body"
        }.use { it.body.bytes() }
        if (clip.isEmpty()) throw Exception("Step TTS returned 0 bytes")
        emit(
            AudioChunk(
                data = clip,
                format = stepAudioFormat(providerSetting.responseFormat),
                sampleRate = providerSetting.sampleRate,
                isLast = true,
            )
        )
    }
}

/** Any [AudioFormat] name matches case-insensitively; anything else (e.g. flac) is labelled MP3. */
internal fun stepAudioFormat(name: String): AudioFormat =
    AudioFormat.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: AudioFormat.MP3

internal fun stepSpeechCall(setting: TTSProviderSetting.Step, text: String): Request = postJson(
    url = setting.baseUrl.trimEnd('/') + "/v1/audio/speech",
    payload = buildJsonObject {
        put("model", setting.model)
        put("input", text)
        put("voice", setting.voice)
        put("responseFormat", setting.responseFormat)
        put("speed", setting.speed)
        put("volume", setting.volume)
        put("sampleRate", setting.sampleRate)
        if (setting.instruction.isNotBlank()) put("instruction", setting.instruction)
    },
    bearer(setting.apiKey),
    "Accept" to "application/octet-stream",
)
