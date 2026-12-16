package com.clma.tts.provider.providers

import android.content.Context
import android.util.Log
import com.clma.common.http.SseEvent
import com.clma.tts.model.AudioChunk
import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSRequest
import com.clma.tts.provider.TTSProvider
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request

private const val MINIMAX_RATE = 32000

/** MiniMax t2a_v2 in streaming mode; audio arrives as hex-encoded MP3 slices. */
class MiniMaxTTSProvider : TTSProvider<TTSProviderSetting.MiniMax> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.MiniMax,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val decoder = MiniMaxStreamDecoder()
        sseAudio(miniMaxSpeechCall(providerSetting, request.text), 60, decoder::accept).collect { emit(it) }
    }
}

internal fun miniMaxSpeechCall(setting: TTSProviderSetting.MiniMax, text: String): Request = postJson(
    url = "${setting.baseUrl}/t2a_v2",
    payload = buildJsonObject {
        put("model", setting.model)
        put("text", text)
        put("stream", true)
        put("output_format", "hex")
        putJsonObject("stream_options") { put("exclude_aggregated_audio", true) }
        putJsonObject("voice_setting") {
            put("voice_id", setting.voiceId)
            put("speed", setting.speed)
        }
    },
    bearer(setting.apiKey),
)

/**
 * Turns MiniMax SSE events into MP3 chunks. Events whose data.audio is missing or unreadable are
 * skipped; when the stream closes after delivering audio an empty terminal chunk is added.
 */
internal class MiniMaxStreamDecoder {
    private var sawAudio = false

    fun accept(event: SseEvent): AudioChunk? = when (event) {
        is SseEvent.Event -> runCatching { audioOf(event.data) }
            .onFailure { Log.w("MiniMaxTTS", "skipping unreadable event", it) }
            .getOrNull()
            ?.let { bytes ->
                sawAudio = true
                AudioChunk(data = bytes, format = AudioFormat.MP3, sampleRate = MINIMAX_RATE)
            }
        SseEvent.Closed -> if (sawAudio) {
            AudioChunk(data = ByteArray(0), format = AudioFormat.MP3, sampleRate = MINIMAX_RATE, isLast = true)
        } else null
        is SseEvent.Failure -> streamFailure("MiniMax TTS", event)
        SseEvent.Open -> null
    }

    private fun audioOf(data: String): ByteArray? {
        val payload = (Json.parseToJsonElement(data) as? JsonObject)?.get("data") as? JsonObject
        val hex = (payload?.get("audio") as? JsonPrimitive)?.takeIf { it.isString }?.content
        return hex?.let(::hexToBytes)
    }
}

/** Decodes a hex string (whitespace ignored); an odd digit count is rejected. */
internal fun hexToBytes(hex: String): ByteArray {
    val digits = hex.filterNot { it.isWhitespace() }
    require(digits.length % 2 == 0) { "Hex string must have even number of characters" }
    return ByteArray(digits.length / 2) { index ->
        digits.substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }
}
