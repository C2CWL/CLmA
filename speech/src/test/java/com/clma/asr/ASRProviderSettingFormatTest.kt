package com.clma.asr

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

/** Pins the stored JSON of every recognition engine setting (all defaults written out). */
class ASRProviderSettingFormatTest {
    private val json = Json { encodeDefaults = true }
    private val fixedId = Uuid.parse("00000000-0000-0000-0000-000000000001")

    private fun pinned(): List<Pair<ASRProviderSetting, String>> = listOf(
        ASRProviderSetting.OpenAIRealtime().copyProvider(id = fixedId) to "{\"type\":\"openai_realtime\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"OpenAI Realtime ASR\",\"apiKey\":\"\",\"websocketUrl\":\"wss://api.openai.com/v1/realtime?intent=transcription\",\"model\":\"gpt-4o-transcribe\",\"language\":\"\",\"prompt\":\"\",\"sampleRate\":24000,\"vadThreshold\":0.5,\"prefixPaddingMs\":300,\"silenceDurationMs\":500}",
        ASRProviderSetting.DashScope().copyProvider(id = fixedId) to "{\"type\":\"dashscope\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"DashScope ASR\",\"apiKey\":\"\",\"websocketUrl\":\"wss://dashscope.aliyuncs.com/api-ws/v1/realtime\",\"model\":\"qwen3-asr-flash-realtime\",\"language\":\"\",\"sampleRate\":16000,\"vadThreshold\":0.0,\"silenceDurationMs\":400}",
        ASRProviderSetting.DashScopeStreaming().copyProvider(id = fixedId) to "{\"type\":\"dashscope_streaming\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"DashScope Streaming ASR\",\"apiKey\":\"\",\"websocketUrl\":\"wss://dashscope.aliyuncs.com/api-ws/v1/inference\",\"model\":\"qwen-audio-3.1-asr-flash-streaming\",\"language\":\"\",\"sampleRate\":16000,\"keepDialect\":false}",
        ASRProviderSetting.Volcengine().copyProvider(id = fixedId) to "{\"type\":\"volcengine\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Volcengine ASR\",\"apiKey\":\"\",\"websocketUrl\":\"wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async\",\"resourceId\":\"volc.seedasr.sauc.duration\",\"language\":\"\",\"silenceDurationMs\":800}",
        ASRProviderSetting.MiMo().copyProvider(id = fixedId) to "{\"type\":\"mimo\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"MiMo ASR\",\"apiKey\":\"\",\"baseUrl\":\"https://api.xiaomimimo.com/v1\",\"model\":\"mimo-v2.5-asr\",\"language\":\"auto\",\"sampleRate\":16000,\"segmentDurationSec\":30}",
        ASRProviderSetting.Step().copyProvider(id = fixedId) to "{\"type\":\"step\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Step ASR\",\"apiKey\":\"\",\"baseUrl\":\"https://api.stepfun.com\",\"model\":\"stepaudio-2.5-asr\",\"language\":\"auto\",\"sampleRate\":16000,\"segmentDurationSec\":30,\"enableItn\":true,\"enableTimestamp\":false,\"hotwords\":[]}",
    )

    @Test
    fun defaults_encode_to_the_pinned_json() {
        for ((setting, expected) in pinned()) {
            assertEquals(expected, json.encodeToString(ASRProviderSetting.serializer(), setting))
        }
    }

    @Test
    fun pinned_json_decodes_back_to_defaults() {
        for ((setting, stored) in pinned()) {
            assertEquals(setting, json.decodeFromString(ASRProviderSetting.serializer(), stored))
        }
    }

    @Test
    fun voice_mode_support() {
        assertTrue(ASRProviderSetting.OpenAIRealtime().supportsServerVadVoiceMode)
        assertTrue(ASRProviderSetting.DashScope().supportsServerVadVoiceMode)
        assertTrue(ASRProviderSetting.Volcengine().supportsServerVadVoiceMode)
        assertFalse(ASRProviderSetting.DashScopeStreaming().supportsServerVadVoiceMode)
        assertFalse(ASRProviderSetting.MiMo().supportsServerVadVoiceMode)
        assertFalse(ASRProviderSetting.Step().supportsServerVadVoiceMode)
        assertEquals(6, ASRProviderSetting.Types.size)
    }

    @Test
    fun levels() {
        assertEquals(0f, calculateRmsAmplitude(ByteArray(8), 8), 0f)
        assertEquals(0f, calculateRmsAmplitude(byteArrayOf(5), 1), 0f)
        val loud = byteArrayOf(0xFF.toByte(), 0x7F, 0xFF.toByte(), 0x7F)
        assertEquals(1f, calculateRmsAmplitude(loud, 4), 1e-4f)
        val half = byteArrayOf(0x00, 0x40, 0x00, 0xC0.toByte()) // +16384, -16384
        assertEquals(0.8997f, calculateRmsAmplitude(half, 4), 1e-3f)
        // only the first readBytes count
        assertEquals(0f, calculateRmsAmplitude(byteArrayOf(0, 0, 0xFF.toByte(), 0x7F), 2), 0f)
    }

    @Test
    fun level_history_keeps_last_32() {
        var history = emptyList<Float>()
        repeat(40) { history = history.appendAmplitude(it.toFloat()) }
        assertEquals(32, history.size)
        assertEquals(8f, history.first(), 0f)
        assertEquals(39f, history.last(), 0f)
    }
}
