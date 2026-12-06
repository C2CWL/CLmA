package com.clma.ai.provider

import com.clma.ai.core.ReasoningLevel
import com.clma.ai.registry.ModelRegistry
import java.net.URI

/**
 * Levels the UI should offer for a given provider/model, derived from how each
 * provider maps [ReasoningLevel] onto API fields.
 *
 * Rules:
 * - [ReasoningLevel.AUTO] is always included.
 * - [ReasoningLevel.OFF] only when the provider can actually disable thinking
 *   (distinct API value, not collapsed onto another effort).
 * - Levels that collapse onto the same API value are represented once (lowest
 *   ordinal in the collapse group).
 * - Unknown provider / null → full [ReasoningLevel.entries] list.
 */
fun supportedReasoningLevels(
    provider: ProviderSetting?,
    model: Model? = null,
): List<ReasoningLevel> {
    if (provider == null) return ReasoningLevel.entries.toList()
    val modelId = model?.modelId.orEmpty()
    return when (provider) {
        is ProviderSetting.Codex -> if (provider.officialChatGptPlan) listOf(ReasoningLevel.AUTO)
            else model?.advertisedReasoningLevels?.let { keep(*it.toTypedArray()) } ?: codexLevels()
        is ProviderSetting.Grok -> grokLevels()
        is ProviderSetting.Claude -> claudeLevels(provider, modelId)
        is ProviderSetting.Google,
        is ProviderSetting.GeminiOAuth -> googleLevels(modelId)
        is ProviderSetting.OpenAI -> openAiLevels(provider, modelId)
        // Local / on-device providers either ignore reasoning or have no graded
        // effort knob — keep AUTO so the control still opens.
        is ProviderSetting.LlamaCppLocal -> listOf(ReasoningLevel.AUTO)
    }
}

/** The chat control must not show a movable slider when the model cannot use it. */
fun chatReasoningLevels(provider: ProviderSetting?, model: Model?): List<ReasoningLevel> =
    if (model == null || ModelAbility.REASONING !in model.abilities) listOf(ReasoningLevel.AUTO)
    else supportedReasoningLevels(provider, model)

/** Gemini MINIMAL is not the same as disabling thinking. */
fun reasoningMinimumIsNotOff(provider: ProviderSetting?, model: Model?): Boolean =
    (provider is ProviderSetting.Google || provider is ProviderSetting.GeminiOAuth) &&
        googleNamedLevels(model?.modelId.orEmpty())?.contains(ReasoningLevel.OFF) == true

/**
 * Map a saved level onto the nearest entry in [supported] (by enum ordinal).
 * Returns [current] unchanged when it is already supported or [supported] is empty.
 */
fun nearestSupportedReasoningLevel(
    current: ReasoningLevel,
    supported: List<ReasoningLevel>,
): ReasoningLevel {
    if (supported.isEmpty() || current in supported) return current
    return supported.minBy { kotlin.math.abs(it.ordinal - current.ordinal) }
}

private fun keep(vararg levels: ReasoningLevel): List<ReasoningLevel> {
    val set = linkedSetOf(ReasoningLevel.AUTO)
    levels.forEach { set.add(it) }
    return ReasoningLevel.entries.filter { it in set }
}

private fun codexLevels(): List<ReasoningLevel> {
    // AUTO→null, OFF→none, LOW/MED/HIGH/XHIGH distinct; MAX collapses to xhigh.
    return keep(
        ReasoningLevel.OFF,
        ReasoningLevel.AUTO,
        ReasoningLevel.LOW,
        ReasoningLevel.MEDIUM,
        ReasoningLevel.HIGH,
        ReasoningLevel.XHIGH,
    )
}

private fun grokLevels(): List<ReasoningLevel> {
    // OFF and AUTO both omit effort (cannot turn thinking off). XHIGH/MAX→high.
    return keep(
        ReasoningLevel.AUTO,
        ReasoningLevel.LOW,
        ReasoningLevel.MEDIUM,
        ReasoningLevel.HIGH,
    )
}

private fun claudeLevels(provider: ProviderSetting.Claude, modelId: String): List<ReasoningLevel> {
    if (runCatching { URI(provider.baseUrl).host }.getOrNull() != "api.anthropic.com") {
        return ReasoningLevel.entries.toList() // A custom relay may expose different levels.
    }
    val name = modelId.lowercase()
    return when {
        listOf("claude-opus-4-6", "claude-sonnet-4-6").any { name == it || name.startsWith("$it-") } ->
            ReasoningLevel.entries.filterNot { it == ReasoningLevel.XHIGH }
        listOf("claude-opus-5-5", "claude-sonnet-5-5", "claude-fable-5", "claude-mythos-5")
            .any { name == it || name.startsWith("$it-") } ->
            ReasoningLevel.entries.filterNot { it == ReasoningLevel.OFF }
        else -> ReasoningLevel.entries.toList()
    }
}

private fun googleNamedLevels(modelId: String): List<ReasoningLevel>? {
    val name = modelId.lowercase().removePrefix("models/")
    fun variant(prefix: String) = name == prefix || name.startsWith("$prefix-")
    val low = ReasoningLevel.LOW
    val mid = ReasoningLevel.MEDIUM
    val high = ReasoningLevel.HIGH
    return when {
        variant("gemini-4-neon") || variant("gemini-4-hydrogen") ->
            keep(low, mid, high, ReasoningLevel.XHIGH)
        variant("gemini-4-carbon") || variant("gemini-4-argon") ||
            variant("gemini-3.8-flash") || variant("gemini-3.1-pro") -> keep(low, mid, high)
        variant("gemini-3-pro") -> keep(low, high)
        variant("gemini-3.1-flash-lite-image") -> keep(ReasoningLevel.OFF, high)
        ModelRegistry.GEMINI_3_SERIES.match(modelId = name) ||
            variant("gemini-3.6-flash") || variant("gemini-3.5-flash-lite") || variant("gemini-3.1-flash-lite") ->
            keep(ReasoningLevel.OFF, low, mid, high)
        else -> null
    }
}

/** Use the same model profile when emitting the wire value as the chat control uses. */
internal fun googleThinkingLevelName(modelId: String, requested: ReasoningLevel): String? {
    val levels = googleNamedLevels(modelId) ?: return null
    return when (nearestSupportedReasoningLevel(requested, levels)) {
        ReasoningLevel.AUTO -> null
        ReasoningLevel.OFF -> "MINIMAL"
        ReasoningLevel.LOW -> "LOW"
        ReasoningLevel.MEDIUM -> "MEDIUM"
        ReasoningLevel.HIGH, ReasoningLevel.MAX -> "HIGH"
        ReasoningLevel.XHIGH -> "XHIGH"
    }
}

internal fun googleUsesThinkingLevels(modelId: String) = googleNamedLevels(modelId) != null

private fun googleLevels(modelId: String): List<ReasoningLevel> =
    googleNamedLevels(modelId) ?: if (modelId.contains(Regex("2\\.5.*pro", RegexOption.IGNORE_CASE))) {
        ReasoningLevel.entries.filterNot { it == ReasoningLevel.OFF }
    } else {
        ReasoningLevel.entries.toList()
    }

private fun openAiLevels(provider: ProviderSetting.OpenAI, modelId: String): List<ReasoningLevel> {
    if (provider.useResponseApi) {
        // ResponseAPI: AUTO omits effort; every other level sends its own effort string.
        return ReasoningLevel.entries.toList()
    }
    val host = runCatching { URI(provider.baseUrl).host.orEmpty() }.getOrDefault("")
    return when (host) {
        "openrouter.ai", "opencode.ai" -> ReasoningLevel.entries.toList()

        "dashscope.aliyuncs.com" -> ReasoningLevel.entries.toList()

        // Boolean on/off only — no effort granularity.
        "ark.cn-beijing.volces.com",
        "chat.intern-ai.org.cn",
        "api.siliconflow.cn",
        "aiping.cn",
        "open.bigmodel.cn",
        "api.xiaomimimo.com",
        "token-plan-cn.xiaomimimo.com",
        "api.moonshot.cn",
        -> keep(ReasoningLevel.OFF, ReasoningLevel.AUTO)

        "api.mistral.ai" -> keep(ReasoningLevel.AUTO)

        "api.deepseek.com" -> {
            // OFF disabled; AUTO no effort; LOW→low; MEDIUM+HIGH→high; XHIGH→xhigh; MAX→max.
            keep(
                ReasoningLevel.OFF,
                ReasoningLevel.AUTO,
                ReasoningLevel.LOW,
                ReasoningLevel.MEDIUM,
                ReasoningLevel.XHIGH,
                ReasoningLevel.MAX,
            )
        }

        "integrate.api.nvidia.com" -> {
            if ("deepseek-v4" in modelId.lowercase()) {
                // OFF→none; LOW/MED/HIGH→high; XHIGH/MAX→max.
                keep(
                    ReasoningLevel.OFF,
                    ReasoningLevel.AUTO,
                    ReasoningLevel.LOW,
                    ReasoningLevel.XHIGH,
                )
            } else {
                // OFF remaps to "low" (cannot disable). Others send their effort.
                keep(
                    ReasoningLevel.AUTO,
                    ReasoningLevel.LOW,
                    ReasoningLevel.MEDIUM,
                    ReasoningLevel.HIGH,
                    ReasoningLevel.XHIGH,
                    ReasoningLevel.MAX,
                )
            }
        }

        else -> {
            // OpenAI official Chat Completions: OFF remaps to "low"; docs list
            // low/medium/high, but the code still forwards xhigh/max as-is.
            keep(
                ReasoningLevel.AUTO,
                ReasoningLevel.LOW,
                ReasoningLevel.MEDIUM,
                ReasoningLevel.HIGH,
                ReasoningLevel.XHIGH,
                ReasoningLevel.MAX,
            )
        }
    }
}
