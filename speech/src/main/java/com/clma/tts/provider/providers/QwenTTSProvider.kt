package com.clma.tts.provider.providers

import android.content.Context
import android.util.Log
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
import java.util.Base64

/** Alibaba Bailian (DashScope) SpeechSynthesizer over SSE; each event carries a base64 audio slice. */
class QwenTTSProvider : TTSProvider<TTSProviderSetting.Qwen> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.Qwen,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val call = qwenSpeechCall(providerSetting, request.text)
        openChecked(call, "QwenTTS", 120, plainFailure("Qwen TTS")).use { reply ->
            reply.body.charStream().buffered().useLines { lines ->
                for (block in sseDataBlocks(lines)) {
                    qwenChunk(block, providerSetting)?.let { emit(it) }
                }
            }
        }
    }
}

/** Validates the setting (old qwen3-tts models and an unfilled {WorkspaceId} are refused) and builds the call. */
internal fun qwenSpeechCall(setting: TTSProviderSetting.Qwen, text: String): Request {
    require(!setting.model.startsWith("qwen3-tts")) {
        "旧版 Qwen3 TTS 模型已不再支持，请在 TTS 设置中改用 qwen-audio-3.1-tts-flash"
    }
    require("{WorkspaceId}" !in setting.baseUrl) {
        "请在 Base URL 中将 {WorkspaceId} 替换为阿里云百炼业务空间 ID"
    }
    return postJson(
        url = setting.baseUrl.trimEnd('/') + "/services/audio/tts/SpeechSynthesizer",
        payload = buildJsonObject {
            put("model", setting.model)
            putJsonObject("input") {
                put("text", text)
                put("voice", setting.voice)
                put("format", setting.format)
                put("sample_rate", setting.sampleRate)
            }
        },
        bearer(setting.apiKey),
        "X-DashScope-SSE" to "enable",
    )
}

/**
 * Groups raw SSE lines into event payloads: the text after "data:" (leading spaces dropped) of
 * consecutive data lines is joined; a blank line or the end of input finishes the event.
 */
internal fun sseDataBlocks(lines: Sequence<String>): Sequence<String> = sequence {
    val pending = StringBuilder()
    for (line in lines) {
        if (line.startsWith("data:")) {
            pending.append(line.substring(5).trimStart())
        } else if (line.isEmpty() && pending.isNotEmpty()) {
            yield(pending.toString())
            pending.setLength(0)
        }
    }
    if (pending.isNotEmpty()) yield(pending.toString())
}

/** One SSE payload to audio; null when it has no audio or cannot be parsed. finish_reason "stop" ends the clip. */
internal fun qwenChunk(payload: String, setting: TTSProviderSetting.Qwen): AudioChunk? = try {
    val output = (Json.parseToJsonElement(payload) as? JsonObject)?.get("output") as? JsonObject
    val audio = output?.get("audio") as? JsonObject
    val encoded = (audio?.get("data") as? JsonPrimitive)?.content.orEmpty()
    if (encoded.isEmpty()) {
        null
    } else {
        AudioChunk(
            data = Base64.getMimeDecoder().decode(encoded),
            format = when (setting.format.lowercase()) {
                "mp3" -> AudioFormat.MP3
                "pcm" -> AudioFormat.PCM
                "opus" -> AudioFormat.OPUS
                else -> AudioFormat.WAV
            },
            sampleRate = setting.sampleRate,
            isLast = (output?.get("finish_reason") as? JsonPrimitive)?.content == "stop",
        )
    }
} catch (e: Exception) {
    Log.e("QwenTTS", "unreadable SSE payload", e)
    null
}
