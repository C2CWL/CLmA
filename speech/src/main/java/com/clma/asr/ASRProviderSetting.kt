package com.clma.asr

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/**
 * A user-configured speech-recognition engine, stored inside the app settings.
 *
 * Persisted format contract: subtype @SerialName values, property names and defaults are read
 * back from existing user data and must not change. ASRProviderSettingFormatTest pins them.
 */
@Serializable
sealed class ASRProviderSetting {
    abstract val id: Uuid
    abstract val name: String

    /** Whether CLmA's adapter for this engine can run hands-free voice mode (server-side VAD). */
    val supportsServerVadVoiceMode: Boolean
        get() = this is OpenAIRealtime || this is DashScope || this is Volcengine

    /** Duplicate with a new identity and/or label, keeping every engine option. */
    abstract fun copyProvider(
        id: Uuid = this.id,
        name: String = this.name,
    ): ASRProviderSetting

    /** OpenAI Realtime transcription session over WebSocket. */
    @Serializable
    @SerialName("openai_realtime")
    data class OpenAIRealtime(
        override val id: Uuid = Uuid.random(),
        override val name: String = "OpenAI Realtime ASR",
        val apiKey: String = "",
        val websocketUrl: String = "wss://api.openai.com/v1/realtime?intent=transcription",
        val model: String = "gpt-4o-transcribe",
        val language: String = "",
        val prompt: String = "",
        val sampleRate: Int = 24000,
        val vadThreshold: Float = 0.5f,
        val prefixPaddingMs: Int = 300,
        val silenceDurationMs: Int = 500,
    ) : ASRProviderSetting() {
        override fun copyProvider(id: Uuid, name: String): ASRProviderSetting = copy(id = id, name = name)
    }

    /** Alibaba Bailian realtime ASR through its OpenAI-Realtime-compatible WebSocket. */
    @Serializable
    @SerialName("dashscope")
    data class DashScope(
        override val id: Uuid = Uuid.random(),
        override val name: String = "DashScope ASR",
        val apiKey: String = "",
        val websocketUrl: String = "wss://dashscope.aliyuncs.com/api-ws/v1/realtime",
        val model: String = "qwen3-asr-flash-realtime",
        val language: String = "",
        val sampleRate: Int = 16000,
        val vadThreshold: Float = 0.0f,
        val silenceDurationMs: Int = 400,
    ) : ASRProviderSetting() {
        override fun copyProvider(id: Uuid, name: String): ASRProviderSetting = copy(id = id, name = name)
    }

    /**
     * Alibaba Bailian streaming ASR over its own task protocol (run-task / continue-task /
     * finish-task JSON commands plus raw PCM frames on the /api-ws/v1/inference endpoint).
     * A blank [language] lets the server detect it; [keepDialect] keeps dialect wording instead
     * of normalising to Mandarin (qwen-audio-3.1-asr-flash-streaming only).
     */
    @Serializable
    @SerialName("dashscope_streaming")
    data class DashScopeStreaming(
        override val id: Uuid = Uuid.random(),
        override val name: String = "DashScope Streaming ASR",
        val apiKey: String = "",
        val websocketUrl: String = "wss://dashscope.aliyuncs.com/api-ws/v1/inference",
        val model: String = "qwen-audio-3.1-asr-flash-streaming",
        val language: String = "",
        val sampleRate: Int = 16000,
        val keepDialect: Boolean = false,
    ) : ASRProviderSetting() {
        override fun copyProvider(id: Uuid, name: String): ASRProviderSetting = copy(id = id, name = name)
    }

    /** Volcengine Doubao big-model streaming ASR (V3 binary WebSocket protocol). */
    @Serializable
    @SerialName("volcengine")
    data class Volcengine(
        override val id: Uuid = Uuid.random(),
        override val name: String = "Volcengine ASR",
        val apiKey: String = "",
        val websocketUrl: String = VOLCENGINE_ASR_WEBSOCKET_URL,
        val resourceId: String = "volc.seedasr.sauc.duration",
        val language: String = "",
        val silenceDurationMs: Int = 800,
    ) : ASRProviderSetting() {
        override fun copyProvider(id: Uuid, name: String): ASRProviderSetting = copy(id = id, name = name)
    }

    /**
     * Xiaomi MiMo ASR: one-shot HTTP recognition (chat/completions with WAV input), so audio is
     * uploaded in pieces of [segmentDurationSec] seconds; 0 uploads only when recording stops.
     */
    @Serializable
    @SerialName("mimo")
    data class MiMo(
        override val id: Uuid = Uuid.random(),
        override val name: String = "MiMo ASR",
        val apiKey: String = "",
        val baseUrl: String = "https://api.xiaomimimo.com/v1",
        val model: String = "mimo-v2.5-asr",
        val language: String = "auto",
        val sampleRate: Int = 16000,
        val segmentDurationSec: Int = 30,
    ) : ASRProviderSetting() {
        override fun copyProvider(id: Uuid, name: String): ASRProviderSetting = copy(id = id, name = name)
    }

    /**
     * StepFun ASR: segmented HTTP uploads of base64 PCM answered as an SSE transcript stream.
     * [segmentDurationSec] 0 uploads only when recording stops; [enableItn] turns spoken numbers
     * into digits; [hotwords] bias recognition towards the given terms.
     */
    @Serializable
    @SerialName("step")
    data class Step(
        override val id: Uuid = Uuid.random(),
        override val name: String = "Step ASR",
        val apiKey: String = "",
        val baseUrl: String = "https://api.stepfun.com",
        val model: String = "stepaudio-2.5-asr",
        val language: String = "auto",
        val sampleRate: Int = 16000,
        val segmentDurationSec: Int = 30,
        val enableItn: Boolean = true,
        val enableTimestamp: Boolean = false,
        val hotwords: List<String> = emptyList(),
    ) : ASRProviderSetting() {
        override fun copyProvider(id: Uuid, name: String): ASRProviderSetting = copy(id = id, name = name)
    }

    companion object {
        /** Every concrete engine type, in the order the settings UI offers them. */
        val Types by lazy {
            listOf(
                OpenAIRealtime::class,
                DashScope::class,
                DashScopeStreaming::class,
                Volcengine::class,
                MiMo::class,
                Step::class,
            )
        }
    }
}

const val VOLCENGINE_ASR_WEBSOCKET_URL = "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async"
