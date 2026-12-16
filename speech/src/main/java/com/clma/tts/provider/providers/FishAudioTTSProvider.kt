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

/** Fish Audio /v1/tts; the output encoding follows the user's chosen format. */
class FishAudioTTSProvider : TTSProvider<TTSProviderSetting.FishAudio> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.FishAudio,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val clip = downloadClip(fishAudioSpeechCall(providerSetting, request.text), "Fish Audio TTS", "FishAudioTTS")
        emit(AudioChunk(data = clip, format = fishAudioFormat(providerSetting.format), isLast = true))
    }
}

/** Maps the configured format name (any case) to [AudioFormat]; unknown names are treated as MP3. */
internal fun fishAudioFormat(name: String): AudioFormat = when (name.lowercase()) {
    "wav" -> AudioFormat.WAV
    "pcm" -> AudioFormat.PCM
    "opus" -> AudioFormat.OPUS
    else -> AudioFormat.MP3
}

internal fun fishAudioSpeechCall(setting: TTSProviderSetting.FishAudio, text: String): Request = postJson(
    url = "${setting.baseUrl}/v1/tts",
    payload = buildJsonObject {
        put("text", text)
        setting.referenceId.takeIf { it.isNotBlank() }?.let { put("reference_id", it) }
        put("format", setting.format)
        put("temperature", setting.temperature)
        put("top_p", setting.topP)
        putJsonObject("prosody") { put("speed", setting.speed) }
        put("chunk_length", setting.chunkLength)
        put("normalize", setting.normalize)
        put("latency", setting.latency)
    },
    bearer(setting.apiKey),
    "model" to setting.model,
)
