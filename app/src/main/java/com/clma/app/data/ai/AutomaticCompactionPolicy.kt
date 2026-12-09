package com.clma.app.data.ai

import com.clma.ai.provider.Model
import com.clma.app.data.ai.document.DocumentInlineBudget
import com.clma.app.data.datastore.AutoCompactionThresholdMode
import com.clma.app.data.datastore.ModelCompactionOverride
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.datastore.getCatalogContextLength
import com.clma.app.data.datastore.getContextCompactionTargetTokens
import com.clma.app.data.datastore.getEffectiveContextLength
import com.clma.app.data.datastore.modelCompactionKey

/** Trigger and summary output budget are separate. Never used in manual compaction. */
internal data class AutomaticCompactionPolicy(
    val mode: AutoCompactionThresholdMode,
    val configured: Int,
    val triggerTokens: Int?,
    val targetTokens: Int,
    val modelThreshold: Boolean,
    val modelTarget: Boolean,
    val fixedTokenFallback: Boolean = false,
)

internal fun Settings.automaticCompactionPolicy(
    model: Model,
    reservedOutputTokens: Int?,
): AutomaticCompactionPolicy {
    val provider = model.findProvider(providers, checkOverwrite = false)
    val override = provider?.let { modelCompactionOverrides[modelCompactionKey(it, model)] }
    val hardWindow = PreSendContextGuard.hardContextLimit(model, getCatalogContextLength(model))
    val inputLimit = modelInputCapacity(hardWindow, reservedOutputTokens)
    val globalWindow = getEffectiveContextLength(model)
    val hasPercentOverride = override?.thresholdPercent?.let {
        it in ModelCompactionOverride.MIN_PERCENT..ModelCompactionOverride.MAX_PERCENT
    } == true
    // A per-model percentage uses the actual model window rather than the global fixed threshold.
    val window = if (hasPercentOverride) hardWindow else globalWindow
    return resolveAutomaticCompactionPolicy(
        override = override,
        globalMode = autoCompactionThresholdMode,
        globalPercent = autoCompactionThresholdPercent,
        globalTokensK = autoCompactionThresholdTokensK,
        window = window,
        inputLimit = inputLimit,
        globalTarget = getContextCompactionTargetTokens(globalWindow),
    )
}

internal fun modelInputCapacity(contextWindow: Int?, maxOutputTokens: Int?): Int? = contextWindow?.let {
    val reserved = maxOutputTokens?.takeIf { tokens -> tokens > 0 }
        ?: DocumentInlineBudget.DEFAULT_RESERVED_OUTPUT_TOKENS.coerceAtMost(it / 2)
    ContextBudgetPlanner.inputCapacity(it, reserved)
}

internal fun resolveAutomaticCompactionPolicy(
    override: ModelCompactionOverride?,
    globalMode: AutoCompactionThresholdMode,
    globalPercent: Int,
    globalTokensK: Int,
    window: Int?,
    inputLimit: Int?,
    globalTarget: Int,
): AutomaticCompactionPolicy {
    val percent = override?.thresholdPercent?.takeIf {
        it in ModelCompactionOverride.MIN_PERCENT..ModelCompactionOverride.MAX_PERCENT
    }
    val tokensK = override?.thresholdTokensK?.takeIf { it in 1..ModelCompactionOverride.MAX_TOKENS_K }
    val targetK = override?.targetTokensK?.takeIf { it in 1..ModelCompactionOverride.MAX_TOKENS_K }
    val mode = when {
        percent != null -> AutoCompactionThresholdMode.PERCENT
        tokensK != null -> AutoCompactionThresholdMode.TOKENS
        else -> globalMode
    }
    val configured = when (mode) {
        AutoCompactionThresholdMode.PERCENT -> percent ?: globalPercent.coerceIn(5, 95)
        AutoCompactionThresholdMode.TOKENS -> tokensK ?: globalTokensK.coerceAtLeast(1)
    }
    val percentageWindow = window?.takeIf { it > 0 }
    val fixedTokenFallback = mode == AutoCompactionThresholdMode.PERCENT && percentageWindow == null
    fun fixedTokens(k: Int) = (k.toLong().coerceAtLeast(1L) * 1_000L)
        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val trigger = when (mode) {
        AutoCompactionThresholdMode.PERCENT -> percentageWindow?.let {
            (it.toLong() * configured / 100L).coerceAtLeast(1).toInt()
        } ?: fixedTokens(globalTokensK)
        AutoCompactionThresholdMode.TOKENS -> fixedTokens(configured)
    }
    return AutomaticCompactionPolicy(
        mode = mode,
        configured = configured,
        triggerTokens = minOf(trigger, inputLimit ?: trigger),
        targetTokens = targetK?.times(1_000) ?: globalTarget,
        modelThreshold = percent != null || tokensK != null,
        modelTarget = targetK != null,
        fixedTokenFallback = fixedTokenFallback,
    )
}
