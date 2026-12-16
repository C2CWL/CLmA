package com.clma.asr.providers

import com.clma.asr.ASRProviderSetting
import com.clma.asr.ASRVoiceTurn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Volcengine big-model ASR, V3 binary protocol. Every frame is a 4-byte header
 * (version 1 / header size 1 word, message type + flags, serialization + compression, reserved)
 * followed by optional big-endian ints and a length-prefixed payload.
 */
internal object VolcengineASRProtocol {
    private const val CLIENT_FULL_REQUEST = 1
    private const val CLIENT_AUDIO = 2
    private const val SERVER_FULL_RESPONSE = 9
    private const val SERVER_ERROR = 15
    private const val FLAG_LAST_AUDIO = 2
    private const val JSON = 1
    private const val GZIP = 1

    /** Session parameters: 16 kHz mono raw PCM, punctuation + ITN on, full results, second pass (VAD). */
    fun request(provider: ASRProviderSetting.Volcengine): ByteArray = buildJsonObject {
        putJsonObject("user") { put("uid", "clma") }
        putJsonObject("audio") {
            put("format", "pcm")
            put("codec", "raw")
            put("rate", 16000)
            put("bits", 16)
            put("channel", 1)
            if (provider.language.isNotBlank()) put("language", provider.language)
        }
        putJsonObject("request") {
            put("model_name", "bigmodel")
            put("enable_itn", true)
            put("enable_punc", true)
            put("show_utterances", true)
            put("result_type", "full")
            put("enable_nonstream", true)
            put("end_window_size", provider.silenceDurationMs.coerceIn(300, 5000))
        }
    }.toString().encodeToByteArray()

    fun initialFrame(provider: ASRProviderSetting.Volcengine): ByteArray =
        frame(CLIENT_FULL_REQUEST, 0, JSON, GZIP, gzip(request(provider)))

    fun audioFrame(pcm: ByteArray, last: Boolean = false): ByteArray =
        frame(CLIENT_AUDIO, if (last) FLAG_LAST_AUDIO else 0, 0, 0, pcm)

    private fun frame(type: Int, flags: Int, serialization: Int, compression: Int, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
            .put(0x11.toByte())
            .put(((type shl 4) or flags).toByte())
            .put(((serialization shl 4) or compression).toByte())
            .put(0.toByte())
            .putInt(payload.size)
            .put(payload)
            .array()

    /** A decoded server frame: the "result" object (if any), whether it is final, or an error text. */
    data class Response(val result: JsonObject?, val isLast: Boolean, val error: String? = null)

    /** Parses one server frame; malformed or truncated frames throw. */
    fun decode(data: ByteArray): Response {
        require(data.size >= 4) { "ASR response header is truncated" }
        val version = (data[0].toInt() and 0xFF) ushr 4
        val headerBytes = (data[0].toInt() and 0x0F) * 4
        require(version == 1 && headerBytes in 4..data.size) { "Invalid ASR response header" }
        val type = (data[1].toInt() and 0xFF) ushr 4
        val flags = data[1].toInt() and 0x0F
        val compression = data[2].toInt() and 0x0F
        require(type == SERVER_FULL_RESPONSE || type == SERVER_ERROR) { "Unsupported ASR response type: $type" }

        val body = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        body.position(headerBytes)
        fun nextInt(): Int {
            require(body.remaining() >= 4) { "ASR response is truncated" }
            return body.int
        }

        val errorCode = if (type == SERVER_ERROR) nextInt() else 0
        val sequence = if (type == SERVER_FULL_RESPONSE && flags and 1 != 0) nextInt() else 0
        if (type == SERVER_FULL_RESPONSE && flags and 4 != 0) nextInt() // event number, unused
        val length = nextInt()
        require(length in 0..body.remaining()) { "Invalid ASR payload size" }
        val raw = ByteArray(length).also { body.get(it) }
        val payload = when (compression) {
            0 -> raw
            GZIP -> GZIPInputStream(raw.inputStream()).use { it.readBytes() }
            else -> error("Unsupported ASR compression: $compression")
        }.decodeToString()

        if (type == SERVER_ERROR) return Response(null, true, "ASR error $errorCode: $payload")
        val result = payload.takeIf { it.isNotBlank() }
            ?.let { Json.parseToJsonElement(it).jsonObject["result"]?.jsonObject }
        return Response(result, isLast = flags and 2 != 0 || sequence < 0)
    }

    /**
     * Advances the voice-mode turn from a full result. The first utterance owns the turn; its id
     * is fixed when first seen (later timestamp corrections do not change it). The turn starts on
     * any recognised text and completes when that first utterance is marked definite.
     */
    fun voiceTurn(current: ASRVoiceTurn, result: JsonObject?): ASRVoiceTurn {
        if (result == null || current.isComplete) return current
        val first = result["utterances"]?.jsonArray?.firstOrNull()?.jsonObject
        val firstText = (first?.get("text") as? JsonPrimitive)?.contentOrNull
        val definite = (first?.get("definite") as? JsonPrimitive)?.booleanOrNull == true
        val wholeText = (result["text"] as? JsonPrimitive)?.contentOrNull
        val id = current.itemId ?: "volc:" + ((first?.get("start_time") as? JsonPrimitive)?.contentOrNull ?: "0")

        val heard = !firstText.isNullOrBlank() || !wholeText.isNullOrBlank()
        val turn = if (heard || definite) current.started(id) else current
        return if (definite && firstText != null) turn.stopped(id).completed(id, firstText) else turn
    }

    private fun gzip(data: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(data) } }.toByteArray()
}
