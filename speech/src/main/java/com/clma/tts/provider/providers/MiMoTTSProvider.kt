package com.clma.tts.provider.providers

import android.content.Context
import com.clma.common.http.SseEvent
import com.clma.tts.model.AudioChunk
import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSRequest
import com.clma.tts.provider.TTSProvider
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request
import java.util.Base64

private const val MIMO_RATE = 24000

/** Xiaomi MiMo: chat/completions streaming with audio deltas (24 kHz PCM16 little-endian). */
class MiMoTTSProvider : TTSProvider<TTSProviderSetting.MiMo> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.MiMo,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val processor = MiMoSseProcessor(model = providerSetting.model, voice = providerSetting.voice)
        sseAudio(miMoSpeechCall(providerSetting, request.text), 120, processor::process).collect { emit(it) }
    }
}

internal fun miMoSpeechCall(setting: TTSProviderSetting.MiMo, text: String): Request = postJson(
    url = "${setting.baseUrl}/chat/completions",
    payload = buildJsonObject {
        put("model", setting.model)
        putJsonArray("messages") {
            addJsonObject {
                put("role", "assistant")
                put("content", text)
            }
        }
        putJsonObject("audio") {
            put("format", "pcm16")
            put("voice", setting.voice)
        }
        put("stream", true)
    },
    "api-key" to setting.apiKey,
)

/**
 * Audio bytes in one MiMo SSE payload (choices[0].delta.audio.data, base64), or null for "[DONE]",
 * a payload without audio, or an empty string. Payloads that are not JSON throw.
 */
internal fun decodeMiMoAudioData(data: String): ByteArray? {
    val payload = data.trim()
    if (payload == "[DONE]") return null
    val root = Json.parseToJsonElement(payload) as? JsonObject
        ?: throw IllegalArgumentException("MiMo SSE payload is not a JSON object")
    val delta = ((root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("delta") as? JsonObject
    val encoded = ((delta?.get("audio") as? JsonObject)?.get("data") as? JsonPrimitive)
        ?.takeIf { it.isString }?.content
    if (encoded.isNullOrBlank()) return null
    return Base64.getDecoder().decode(encoded)
}

/**
 * Feeds MiMo SSE events and yields PCM chunks. Closing the stream yields an empty terminal chunk,
 * or fails if no audio ever arrived.
 */
internal class MiMoSseProcessor(model: String, voice: String) {
    private val tags = mapOf("provider" to "mimo", "model" to model, "voice" to voice)
    private var gotAudio = false

    fun process(event: SseEvent): AudioChunk? = when (event) {
        is SseEvent.Event -> decodeMiMoAudioData(event.data)?.let { pcm ->
            gotAudio = true
            AudioChunk(data = pcm, format = AudioFormat.PCM, sampleRate = MIMO_RATE, metadata = tags)
        }
        SseEvent.Closed -> {
            check(gotAudio) { "MiMo TTS returned no audio chunks" }
            AudioChunk(data = ByteArray(0), format = AudioFormat.PCM, sampleRate = MIMO_RATE, isLast = true, metadata = tags)
        }
        is SseEvent.Failure -> streamFailure("MiMo TTS", event)
        SseEvent.Open -> null
    }
}
