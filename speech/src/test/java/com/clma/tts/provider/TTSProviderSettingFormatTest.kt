package com.clma.tts.provider

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.uuid.Uuid

/**
 * Pins the stored JSON of every engine setting with all defaults written out. A failure here means
 * existing users' saved settings would no longer load the same way.
 */
class TTSProviderSettingFormatTest {
    private val json = Json { encodeDefaults = true }
    private val fixedId = Uuid.parse("00000000-0000-0000-0000-000000000001")

    private fun pinned(): List<Pair<TTSProviderSetting, String>> = listOf(
        TTSProviderSetting.OpenAI().copyProvider(id = fixedId) to "{\"type\":\"openai\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"OpenAI TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://api.openai.com/v1\",\"model\":\"gpt-4o-mini-tts\",\"voice\":\"alloy\"}",
        TTSProviderSetting.Gemini().copyProvider(id = fixedId) to "{\"type\":\"gemini\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Gemini TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://generativelanguage.googleapis.com/v1beta\",\"model\":\"gemini-2.5-flash-preview-tts\",\"voiceName\":\"Kore\"}",
        TTSProviderSetting.SystemTTS().copyProvider(id = fixedId) to "{\"type\":\"system\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"System TTS\",\"speechRate\":1.0,\"pitch\":1.0}",
        TTSProviderSetting.MiniMax().copyProvider(id = fixedId) to "{\"type\":\"minimax\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"MiniMax TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://api.minimaxi.com/v1\",\"model\":\"speech-2.8-hd\",\"voiceId\":\"female-shaonv\",\"speed\":1.0}",
        TTSProviderSetting.Qwen().copyProvider(id = fixedId) to "{\"type\":\"qwen\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Qwen TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1\",\"model\":\"qwen-audio-3.1-tts-flash\",\"voice\":\"longanhuan_v3.6\",\"format\":\"wav\",\"sampleRate\":24000}",
        TTSProviderSetting.Groq().copyProvider(id = fixedId) to "{\"type\":\"groq\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Groq TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://api.groq.com/openai/v1\",\"model\":\"canopylabs/orpheus-v1-english\",\"voice\":\"austin\"}",
        TTSProviderSetting.XAI().copyProvider(id = fixedId) to "{\"type\":\"xai\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"xAI TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://api.x.ai/v1\",\"voiceId\":\"eve\",\"language\":\"auto\"}",
        TTSProviderSetting.MiMo().copyProvider(id = fixedId) to "{\"type\":\"mimo\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"MiMo TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://api.xiaomimimo.com/v1\",\"model\":\"mimo-v2.5-tts\",\"voice\":\"mimo_default\"}",
        TTSProviderSetting.ElevenLabs().copyProvider(id = fixedId) to "{\"type\":\"elevenlabs\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"ElevenLabs TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://api.elevenlabs.io\",\"model\":\"eleven_v4\",\"voiceId\":\"JBFqnCBsd6RMkjVDRZzb\",\"stability\":0.5,\"similarityBoost\":0.75}",
        TTSProviderSetting.Step().copyProvider(id = fixedId) to "{\"type\":\"step\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Step TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://api.stepfun.com\",\"model\":\"step-tts-mini\",\"voice\":\"elegantgentle-female\",\"responseFormat\":\"mp3\",\"speed\":1.0,\"volume\":1.0,\"sampleRate\":24000,\"instruction\":\"\"}",
        TTSProviderSetting.FishAudio().copyProvider(id = fixedId) to "{\"type\":\"fish-audio\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Fish Audio TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://api.fish.audio\",\"model\":\"s2.1-pro\",\"referenceId\":\"\",\"temperature\":0.7,\"speed\":1.0,\"format\":\"mp3\",\"topP\":0.7,\"chunkLength\":300,\"normalize\":true,\"latency\":\"normal\"}",
        TTSProviderSetting.Volcengine().copyProvider(id = fixedId) to "{\"type\":\"volcengine\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Volcengine TTS\",\"apiKey\":\"\",\"baseUrl\":\"https://openspeech.bytedance.com\",\"resourceId\":\"seed-tts-2.0\",\"speaker\":\"zh_female_vv_uranus_bigtts\",\"speechRate\":0}",
    )

    @Test
    fun defaults_encode_to_the_pinned_json() {
        for ((setting, expected) in pinned()) {
            assertEquals(expected, json.encodeToString(TTSProviderSetting.serializer(), setting))
        }
    }

    @Test
    fun pinned_json_decodes_back_to_defaults() {
        for ((setting, stored) in pinned()) {
            assertEquals(setting, json.decodeFromString(TTSProviderSetting.serializer(), stored))
        }
    }

    @Test
    fun minimal_stored_entry_falls_back_to_defaults() {
        val decoded = Json.decodeFromString(
            TTSProviderSetting.serializer(),
            """{"type":"fish-audio","id":"00000000-0000-0000-0000-000000000001"}""",
        )
        assertEquals(TTSProviderSetting.FishAudio(id = fixedId), decoded)
    }

    @Test
    fun copy_provider_keeps_vendor_options() {
        val original = TTSProviderSetting.ElevenLabs(id = fixedId, apiKey = "k", stability = 0.2f)
        val copy = original.copyProvider(name = "Renamed") as TTSProviderSetting.ElevenLabs
        assertEquals("Renamed", copy.name)
        assertEquals(fixedId, copy.id)
        assertEquals("k", copy.apiKey)
        assertEquals(0.2f, copy.stability, 0f)
    }

    @Test
    fun type_list_covers_every_engine() {
        assertEquals(12, TTSProviderSetting.Types.size)
    }
}
