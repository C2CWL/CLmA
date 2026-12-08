package com.clma.ai.provider

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.clma.ai.core.ReasoningLevel
import kotlin.uuid.Uuid

@Serializable
data class Model(
    val modelId: String = "",
    val displayName: String = "",
    val id: Uuid = Uuid.random(),
    val type: ModelType = ModelType.CHAT,
    val customHeaders: List<CustomHeader> = emptyList(),
    val customBodies: List<CustomBody> = emptyList(),
    val inputModalities: List<Modality> = listOf(Modality.TEXT),
    val outputModalities: List<Modality> = listOf(Modality.TEXT),
    val abilities: List<ModelAbility> = emptyList(),
    val tools: Set<BuiltInTools> = emptySet(),
    val providerOverwrite: ProviderSetting? = null,
    /**
     * Per-model thinking depth. Null falls back to the assistant-level setting
     * (migration path); once the user adjusts it here, this takes precedence.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val reasoningLevel: ReasoningLevel? = null,
    /** Codex service tier: null = model default, "fast" = opt into faster, higher-usage serving. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val serviceTier: String? = null,
    /**
     * When true, this model accepts OpenAI-style `service_tier` (Standard / Fast) even if its
     * provider is not Codex — e.g. a relay that forwards the field. Codex providers ignore this
     * flag and always expose the speed control. Omitted from saved JSON when false.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val supportsSpeedTiers: Boolean = false,
    // User-entered window, including a previously stored legacy window.
    val contextLength: Int? = null,
    val supportedParameters: List<String> = emptyList(),
    val pricePromptPerToken: Double? = null,
    val priceCompletionPerToken: Double? = null,
    /**
     * P2-11d - explicit user-owned pricing for this model, including off-peak rates. Null
     * falls back to the per-token metadata above and then to no cost at all.
     */
    val pricing: ModelPricing? = null,
    /** Exact reasoning stops advertised by a provider, when its model list includes them. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val advertisedReasoningLevels: List<ReasoningLevel>? = null,
    /** Window returned by model discovery, distinct from the manually set window. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val advertisedContextLength: Int? = null,
)

@Serializable
enum class ModelType {
    CHAT,
    IMAGE,
    VIDEO,
    EMBEDDING,
}

@Serializable
enum class Modality {
    TEXT,
    IMAGE,

    /** D3 — the model accepts audio input (recordings it can listen to). */
    AUDIO,

    /** D3 — the model accepts video input (clips it can watch). */
    VIDEO,
}

@Serializable
enum class ModelAbility {
    TOOL,
    REASONING,
}

// 模型(提供商)提供的内置工具选项
@Serializable
sealed class BuiltInTools {
    // https://ai.google.dev/gemini-api/docs/google-search?hl=zh-cn
    @Serializable
    @SerialName("search")
    data object Search : BuiltInTools()

    // https://ai.google.dev/gemini-api/docs/url-context?hl=zh-cn
    @Serializable
    @SerialName("url_context")
    data object UrlContext : BuiltInTools()

    @Serializable
    @SerialName("image_generation")
    data object ImageGeneration : BuiltInTools()
}



