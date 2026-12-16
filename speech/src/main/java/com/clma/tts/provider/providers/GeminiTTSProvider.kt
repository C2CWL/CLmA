package com.clma.tts.provider.providers

import android.content.Context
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
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request
import java.util.Base64

/** Gemini generateContent with AUDIO output; Google returns 24 kHz 16-bit mono PCM as base64. */
class GeminiTTSProvider : TTSProvider<TTSProviderSetting.Gemini> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.Gemini,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val reply = downloadClip(geminiSpeechCall(providerSetting, request.text), "Gemini TTS", "GeminiTTS", 30)
        val pcm = geminiPcm(reply.decodeToString())
        emit(AudioChunk(data = pcm, format = AudioFormat.PCM, sampleRate = 24000, isLast = true))
    }
}

internal fun geminiSpeechCall(setting: TTSProviderSetting.Gemini, text: String): Request = postJson(
    url = "${setting.baseUrl}/models/${setting.model}:generateContent",
    payload = buildJsonObject {
        putJsonArray("contents") {
            addJsonObject { putJsonArray("parts") { addJsonObject { put("text", text) } } }
        }
        putJsonObject("generationConfig") {
            putJsonArray("responseModalities") { add("AUDIO") }
            putJsonObject("speechConfig") {
                putJsonObject("voiceConfig") {
                    putJsonObject("prebuiltVoiceConfig") { put("voiceName", setting.voiceName) }
                }
            }
        }
        put("model", setting.model)
    },
    "x-goog-api-key" to setting.apiKey,
)

/** Pulls candidates[0].content.parts[0].inlineData.data out of a reply and base64-decodes it. */
internal fun geminiPcm(replyJson: String): ByteArray {
    val root = Json.parseToJsonElement(replyJson) as? JsonObject
    val firstPart = ((root?.get("candidates") as? JsonArray)?.firstOrNull() as? JsonObject)
        ?.let { it["content"] as? JsonObject }
        ?.let { (it["parts"] as? JsonArray)?.firstOrNull() as? JsonObject }
    val encoded = ((firstPart?.get("inlineData") as? JsonObject)?.get("data") as? JsonPrimitive)
        ?.takeIf { it.isString }?.content
        ?: throw Exception("No audio data returned from Gemini TTS")
    return Base64.getMimeDecoder().decode(encoded)
}
