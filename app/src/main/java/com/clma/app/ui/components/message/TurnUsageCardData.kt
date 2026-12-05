package com.clma.app.ui.components.message

import com.clma.app.data.usage.UsageCallView
import com.clma.app.data.usage.UsagePurpose

internal data class TurnUsageInput(
    val hits: Long,
    val writes: Long,
    val uncached: Long,
    val unknown: Long,
    val hasCacheReport: Boolean,
    val hitPercent: Int?,
)

internal fun usageCardInput(calls: List<UsageCallView>): TurnUsageInput {
    var hits = 0L
    var writes = 0L
    var uncached = 0L
    var unknown = 0L
    var hitBase = 0L
    var reported = false
    for (call in calls) {
        val input = call.inputTokens.coerceAtLeast(0).toLong()
        val hit = if (call.cachedTokensReported) call.cachedTokens.toLong().coerceIn(0, input) else 0L
        val write = (call.cacheWriteTokens?.toLong() ?: 0L).coerceIn(0, input - hit)
        val remainder = input - hit - write
        val miss = call.cacheMissTokens?.toLong()?.coerceIn(0, remainder)
            ?: if (call.cachedTokensReported) remainder else 0L
        if (call.cachedTokensReported) hitBase += input
        reported = reported || call.cachedTokensReported || call.cacheWriteTokens != null || call.cacheMissTokens != null
        hits += hit
        writes += write
        uncached += miss
        unknown += remainder - miss
    }
    return TurnUsageInput(
        hits, writes, uncached, unknown, reported,
        hitPercent = hitBase.takeIf { it > 0L }?.let { (hits * 100 / it).toInt() },
    )
}

/** Whole-turn billed usage counts repeated context. A window indicator uses only the last chat call. */
internal fun usageCardLastContext(calls: List<UsageCallView>, modelKey: String): Long? {
    val call = calls.lastOrNull { it.purpose == UsagePurpose.MAIN.name || it.purpose == UsagePurpose.TOOL_LOOP.name }
        ?: return null
    if (call.modelKey != modelKey) return null
    return (call.totalTokens?.takeIf { it > 0 }?.toLong()
        ?: (call.inputTokens.toLong() + call.outputTokens)).takeIf { it > 0 }
}

/** Select the opening model call by purpose, not by an earlier background call's timestamp. */
internal data class TurnCallDetails(
    val opening: UsageCallView?,
    val toolContinuations: List<UsageCallView>,
    val other: List<UsageCallView>,
)

internal fun usageCardCallDetails(calls: List<UsageCallView>): TurnCallDetails {
    val first = calls.indexOfFirst { it.purpose == UsagePurpose.MAIN.name }
    return TurnCallDetails(
        opening = calls.getOrNull(first),
        toolContinuations = calls.filter { it.purpose == UsagePurpose.TOOL_LOOP.name },
        other = calls.filterIndexed { index, call -> index != first && call.purpose != UsagePurpose.TOOL_LOOP.name },
    )
}
