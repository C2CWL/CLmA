package com.clma.asr.providers

import android.content.Context
import android.util.Log
import com.clma.asr.ASRController
import com.clma.asr.ASRProviderSetting
import com.clma.asr.ASRState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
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

private const val LOG_TAG = "StepASR"
/** Pieces shorter than 0.1 s (16 kHz) are dropped: the server rejects too-short audio. */
private const val SHORTEST_PIECE_BYTES = 3200
private const val ATTEMPTS = 3

/**
 * StepFun ASR: pieces of base64 PCM are posted to /v1/audio/asr/sse and the transcript is read
 * from the SSE answer. A failed piece (network, HTTP or error event) is tried up to 3 times.
 */
class StepASRController(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val provider: ASRProviderSetting.Step,
) : ASRController {
    private val recognizer = SegmentedRecognizer(
        context = context,
        sampleRate = provider.sampleRate,
        segmentDurationSec = provider.segmentDurationSec,
        engineLabel = "Step ASR",
        logTag = LOG_TAG,
    ) { pcm -> recognize(pcm) }

    override val state: StateFlow<ASRState> get() = recognizer.state

    override fun start(onTranscriptChange: (String) -> Unit) = recognizer.start(onTranscriptChange)
    override fun stop() = recognizer.stop()
    override fun dispose() = recognizer.dispose()

    private suspend fun recognize(pcm: ByteArray): String {
        if (pcm.size < SHORTEST_PIECE_BYTES) return ""
        val call = stepAsrCall(provider, pcm)
        var lastFailure: IOException? = null
        for (attempt in 1..ATTEMPTS) {
            try {
                return withContext(Dispatchers.IO) {
                    httpClient.newCall(call).execute().use { reply ->
                        if (!reply.isSuccessful) throw IOException("Step ASR HTTP ${reply.code}: ${reply.body.string()}")
                        reply.body.charStream().buffered().useLines { stepTranscriptFromSse(it) }
                    }
                }
            } catch (e: IOException) {
                lastFailure = e
                Log.w(LOG_TAG, "piece upload attempt $attempt/$ATTEMPTS failed: ${e.message}")
                if (attempt < ATTEMPTS) delay(300L * attempt)
            }
        }
        throw lastFailure ?: IOException("Step ASR request failed")
    }
}

internal fun stepAsrCall(setting: ASRProviderSetting.Step, pcm: ByteArray): Request {
    val payload = buildJsonObject {
        putJsonObject("audio") {
            put("data", Base64.getEncoder().encodeToString(pcm))
            putJsonObject("input") {
                putJsonObject("transcription") {
                    put("model", setting.model)
                    put("enable_itn", setting.enableItn)
                    put("enable_timestamp", setting.enableTimestamp)
                    if (setting.language.isNotBlank()) put("language", setting.language)
                    if (setting.hotwords.isNotEmpty()) putJsonArray("hotwords") { setting.hotwords.forEach { add(it) } }
                }
                putJsonObject("format") {
                    put("type", "pcm")
                    put("codec", "pcm_s16le")
                    put("rate", setting.sampleRate)
                    put("bits", 16)
                    put("channel", 1)
                }
            }
        }
    }
    return Request.Builder()
        .url(setting.baseUrl.trimEnd('/') + "/v1/audio/asr/sse")
        .addHeader("Authorization", "Bearer ${setting.apiKey}")
        .addHeader("Accept", "text/event-stream")
        .post(payload.toString().toRequestBody("application/json".toMediaType()))
        .build()
}

/**
 * Reads a Step ASR SSE answer into the final transcript (trimmed).
 *
 * Events are separated by blank lines; ":" lines are comments; "event:" names the event and
 * "data:" lines are joined with newlines. The event name falls back to the JSON "type" field.
 * transcript.text.delta appends, transcript.text.done replaces the text (when non-blank) and ends
 * reading, "[DONE]" ends reading, an error event throws IOException, and any other event appends
 * whatever text it carries.
 */
internal fun stepTranscriptFromSse(lines: Sequence<String>): String {
    val text = StringBuilder()
    var name: String? = null
    val data = mutableListOf<String>()

    fun flush(): Boolean {
        if (name == null && data.isEmpty()) return false
        val finished = applyStepEvent(name, data.joinToString("\n"), text)
        name = null
        data.clear()
        return finished
    }

    for (line in lines) {
        if (line.isEmpty()) {
            if (flush()) return text.toString().trim()
            continue
        }
        if (line.startsWith(":")) continue
        val colon = line.indexOf(':')
        val field = if (colon < 0) line else line.substring(0, colon)
        val value = if (colon < 0) "" else line.substring(colon + 1).removePrefix(" ")
        when (field) {
            "event" -> name = value
            "data" -> data += value
        }
    }
    flush()
    return text.toString().trim()
}

/** Applies one event to [text]; true when reading should stop. */
private fun applyStepEvent(name: String?, data: String, text: StringBuilder): Boolean {
    if (data == "[DONE]") return true
    val json = runCatching { Json.parseToJsonElement(data) as? JsonObject }.getOrNull()
    val type = name?.takeIf { it.isNotBlank() }
        ?: (json?.get("type") as? JsonPrimitive)?.contentOrBlank()?.takeIf { it.isNotBlank() }
    when (type) {
        "transcript.text.delta" -> text.append(stepText(json) ?: if (json == null) data else "")
        "transcript.text.done" -> {
            stepText(json)?.let {
                text.setLength(0)
                text.append(it)
            }
            return true
        }
        "error" -> throw IOException("Step ASR error: " + stepErrorMessage(json, data))
        else -> stepText(json)?.let { text.append(it) }
    }
    return false
}

private fun JsonPrimitive.contentOrBlank(): String = if (this is JsonNull) "" else content

/**
 * The first non-blank text found under delta / text / content / transcript (descending into
 * objects), then inside data / result / transcript objects; null when there is none.
 */
internal fun stepText(json: JsonObject?): String? {
    if (json == null) return null
    for (key in listOf("delta", "text", "content", "transcript")) {
        val found = when (val value: JsonElement? = json[key]) {
            null, JsonNull -> null
            is JsonObject -> stepText(value)
            is JsonPrimitive -> value.content
            is JsonArray -> value.toString()
        }
        if (!found.isNullOrBlank()) return found
    }
    for (key in listOf("data", "result", "transcript")) {
        val found = stepText(json[key] as? JsonObject)
        if (!found.isNullOrBlank()) return found
    }
    return null
}

private fun stepErrorMessage(json: JsonObject?, raw: String): String {
    if (json == null) return raw
    val nested = ((json["error"] as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrBlank()
    if (!nested.isNullOrBlank()) return nested
    return (json["message"] as? JsonPrimitive)?.contentOrBlank() ?: raw
}
