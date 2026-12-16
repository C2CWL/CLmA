package com.clma.tts.provider.providers

import android.content.Context
import com.clma.common.http.SseEvent
import com.clma.tts.model.AudioChunk
import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSRequest
import com.clma.tts.provider.TTSProvider
import com.clma.tts.provider.TTSProviderException
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64
import kotlin.uuid.Uuid

private const val VOLC_OK = 0
private const val VOLC_DONE = 20000000

/** Volcengine Doubao speech, V3 one-way SSE (docs: volcengine.com/docs/6561/1598757). */
class VolcengineTTSProvider : TTSProvider<TTSProviderSetting.Volcengine> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.Volcengine,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val call = buildVolcengineTTSRequest(providerSetting, request.text)
        val processor = VolcengineTTSStreamProcessor()
        sseAudio(call, 120, processor::process).collect { emit(it) }
    }
}

/** Builds the SSE call; key, text, resource id and speaker must all be non-blank. */
internal fun buildVolcengineTTSRequest(setting: TTSProviderSetting.Volcengine, text: String): Request {
    require(setting.apiKey.isNotBlank()) { "Volcengine TTS API Key is required" }
    require(text.isNotBlank()) { "Volcengine TTS text is empty" }
    require(setting.resourceId.isNotBlank()) { "Volcengine TTS Resource ID is required" }
    require(setting.speaker.isNotBlank()) { "Volcengine TTS speaker is required" }
    val payload = buildJsonObject {
        putJsonObject("user") { put("uid", setting.id.toString()) }
        putJsonObject("req_params") {
            put("text", text)
            put("speaker", setting.speaker.trim())
            putJsonObject("audio_params") {
                put("format", "mp3")
                put("speech_rate", setting.speechRate.coerceIn(-50, 100))
            }
        }
    }
    return Request.Builder()
        .url(setting.baseUrl.trim().trimEnd('/') + "/api/v3/tts/unidirectional/sse")
        .header("Accept", "text/event-stream")
        .header("X-Api-Resource-Id", setting.resourceId.trim())
        .header("X-Api-Request-Id", Uuid.random().toString())
        .header("X-Api-Key", setting.apiKey.trim())
        .post(payload.toString().toRequestBody("application/json".toMediaType()))
        .build()
}

/**
 * Each event is {code, message, data}. code 0 carries audio, code 20000000 marks completion (and
 * must come after some audio); any other code is an error. A close before completion is an error.
 */
internal class VolcengineTTSStreamProcessor {
    private var gotAudio = false

    fun process(event: SseEvent): AudioChunk? = when (event) {
        is SseEvent.Event -> onPayload(event.data)
        SseEvent.Closed -> error("Volcengine TTS stream closed before synthesis completed")
        is SseEvent.Failure -> throw TTSProviderException(
            message = "Volcengine TTS streaming failed: ${event.response?.code ?: "network error"}",
            statusCode = event.response?.code ?: 503,
            cause = event.throwable,
        )
        SseEvent.Open -> null
    }

    private fun onPayload(data: String): AudioChunk? {
        val root = Json.parseToJsonElement(data) as JsonObject
        val code = (root["code"] as JsonPrimitive).intOrNull ?: error("Volcengine TTS reply without code")
        val message = (root["message"] as? JsonPrimitive)?.content.orEmpty()
        check(code == VOLC_OK || code == VOLC_DONE) { "Volcengine TTS error $code: $message" }
        val encoded = (root["data"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val audio = if (encoded.isNullOrBlank()) ByteArray(0) else Base64.getDecoder().decode(encoded)
        if (audio.isNotEmpty()) gotAudio = true
        val done = code == VOLC_DONE
        if (done) check(gotAudio) { "Volcengine TTS returned no audio" }
        if (!done && audio.isEmpty()) return null
        return AudioChunk(data = audio, format = AudioFormat.MP3, isLast = done)
    }
}
