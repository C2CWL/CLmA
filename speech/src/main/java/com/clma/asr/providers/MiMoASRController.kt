package com.clma.asr.providers

import android.content.Context
import com.clma.asr.ASRController
import com.clma.asr.ASRProviderSetting
import com.clma.asr.ASRState
import com.clma.tts.controller.wrapPcmAsWav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64

/**
 * Xiaomi MiMo ASR. MiMo only offers one-shot recognition through chat/completions, so audio is
 * uploaded in pieces, each wrapped as WAV (MiMo accepts WAV/MP3, not raw PCM).
 */
class MiMoASRController(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val provider: ASRProviderSetting.MiMo,
) : ASRController {
    private val recognizer = SegmentedRecognizer(
        context = context,
        sampleRate = provider.sampleRate,
        segmentDurationSec = provider.segmentDurationSec,
        engineLabel = "MiMo ASR",
        logTag = "MiMoASR",
    ) { pcm -> recognize(pcm) }

    override val state: StateFlow<ASRState> get() = recognizer.state

    override fun start(onTranscriptChange: (String) -> Unit) = recognizer.start(onTranscriptChange)
    override fun stop() = recognizer.stop()
    override fun dispose() = recognizer.dispose()

    private suspend fun recognize(pcm: ByteArray): String = withContext(Dispatchers.IO) {
        httpClient.newCall(miMoAsrCall(provider, pcm)).execute().use { reply ->
            val body = reply.body.string()
            if (!reply.isSuccessful) throw IOException("MiMo ASR HTTP ${reply.code}: $body")
            miMoAsrText(body)
        }
    }
}

/** chat/completions request carrying the piece as a base64 WAV data URL; asr_options only for a set language. */
internal fun miMoAsrCall(setting: ASRProviderSetting.MiMo, pcm: ByteArray): Request {
    val wav = Base64.getEncoder().encodeToString(wrapPcmAsWav(pcm, setting.sampleRate))
    val payload = buildJsonObject {
        put("model", setting.model)
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                putJsonArray("content") {
                    addJsonObject {
                        put("type", "input_audio")
                        putJsonObject("input_audio") { put("data", "data:audio/wav;base64,$wav") }
                    }
                }
            }
        }
        if (setting.language.isNotBlank()) putJsonObject("asr_options") { put("language", setting.language) }
    }
    return Request.Builder()
        .url(setting.baseUrl.trimEnd('/') + "/chat/completions")
        .addHeader("api-key", setting.apiKey)
        .post(payload.toString().toRequestBody("application/json".toMediaType()))
        .build()
}

/** choices[0].message.content, trimmed; "" when absent. A body that is not JSON throws IOException. */
internal fun miMoAsrText(body: String): String {
    val root = runCatching { Json.parseToJsonElement(body) as JsonObject }.getOrElse {
        throw IOException("MiMo ASR response is not valid JSON: $body")
    }
    val message = ((root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("message") as? JsonObject
    return (message?.get("content") as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
}
