package com.clma.app.ui.components.message

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Clock02
import me.rerere.hugeicons.stroke.CoinsDollar
import me.rerere.hugeicons.stroke.Cpu
import me.rerere.hugeicons.stroke.Download04
import me.rerere.hugeicons.stroke.Upload02
import com.clma.app.R
import androidx.compose.ui.graphics.vector.ImageVector
import com.clma.app.data.usage.TurnUsageView
import com.clma.app.data.usage.TurnFooter
import com.clma.app.data.usage.UsageCallView
import com.clma.app.data.usage.UsagePurpose
import com.clma.app.utils.formatNumber
import com.clma.app.utils.toFixed
import kotlin.math.roundToInt

@Composable
internal fun TurnUsageLine(
    footer: TurnFooter,
    modifier: Modifier = Modifier,
) {
    val totals = footer.usage
    var open by remember { mutableStateOf(false) }
    Column(modifier.padding(horizontal = 4.dp)) {
        FlowRow(
            modifier = Modifier.clickable(enabled = totals != null) { open = !open },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (totals == null) Text(stringResource(R.string.chat_message_turn_pending))
            else UsageTotals(totals)
            ElapsedStat(footer)
            if (totals != null) {
                val label = if (open) R.string.chat_message_turn_collapse else R.string.chat_message_turn_expand
                Icon(
                    if (open) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                    stringResource(label),
                    Modifier.size(12.dp),
                )
            }
        }
        if (totals != null) {
            AnimatedVisibility(visible = open) {
                Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TurnInterjectionDetails(footer.interjectionTimesMs)
                    UsageCoverageHint(footer.running)
                    for (call in totals.calls) CallBreakdown(call)
                    CollapseLink { open = false }
                }
            }
        }
    }
}

@Composable
private fun Metric(glyph: ImageVector, description: Int, value: String) {
    StatsItem(icon = { Icon(glyph, stringResource(description), Modifier.size(12.dp)) }) { Text(value) }
}

@Composable
private fun UsageTotals(usage: TurnUsageView) {
    val count = usage.callCount
    Text(pluralStringResource(R.plurals.chat_usage_reported_calls_summary, count, count))
    val total = usage.inputTokens + usage.outputTokens
    Text(stringResource(R.string.chat_message_turn_total_tokens, total.tokenLabel()))
    Metric(HugeIcons.Upload02, R.string.accessibility_input_tokens, "${usage.inputTokens.tokenLabel()} tokens")
    val prompt = usage.cachePromptTokens
    if (usage.cacheReported && prompt > 0) {
        val hits = minOf(usage.cacheHitTokens, prompt)
        val misses = prompt - hits
        Text(stringResource(R.string.ui_cache_ratio, hits.tokenLabel(), misses.tokenLabel(), hits * 100 / prompt))
    }
    Metric(HugeIcons.Download04, R.string.accessibility_output_tokens, "${usage.outputTokens.tokenLabel()} tokens")
    usage.tokensPerSecond?.let {
        Metric(HugeIcons.Cpu, R.string.chat_message_turn_speed, "${it.roundToInt()} tok/s")
    }
    turnUsageCostLabel(usage.providerCostUsd, usage.costMicros)?.let {
        Metric(HugeIcons.CoinsDollar, R.string.accessibility_cost, it)
    }
}

@Composable
private fun ElapsedStat(footer: TurnFooter) {
    val active = footer.running
    var tick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active) {
        while (active) {
            tick = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val now = tick
    val end = footer.finishedAtMs ?: if (active) now else return
    val duration = (end - footer.startedAtMs).coerceAtLeast(0L)
    Metric(HugeIcons.Clock02, R.string.chat_message_turn_elapsed, turnDurationLabel(duration))
}

internal fun turnDurationLabel(ms: Long): String {
    val seconds = ms / 1000
    if (seconds < 60) return (ms / 1000.0).toFixed(1) + "s"
    val remainder = (seconds % 60).toString().padStart(2, '0')
    return "${seconds / 60}m ${remainder}s"
}

internal fun turnUsageCostLabel(providerCostUsd: Double?, costMicros: Long?): String? = when {
    providerCostUsd != null && providerCostUsd > 0.0 -> formatCost(providerCostUsd)
    costMicros != null && costMicros > 0L -> "~" + formatCost(costMicros / 1_000_000.0)
    else -> null
}

@Composable
private fun CallBreakdown(call: UsageCallView) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(purposeResource(call.purpose)), Modifier.padding(end = 2.dp))
        Text("${call.inputTokens.formatNumber()}→${call.outputTokens.formatNumber()}")
        if (call.cachedTokensReported && call.cachedTokens > 0) Text(stringResource(R.string.ui_hits, call.cachedTokens.formatNumber()))
        val latency = call.latencyMs
        if (latency != null) {
            Text(turnDurationLabel(latency))
            if (latency > 0) Text("${(call.outputTokens * 1000.0 / latency).roundToInt()} tok/s")
        }
    }
}

@Composable
private fun CollapseLink(close: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    Row(
        Modifier.clickable(onClick = close).padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(HugeIcons.ArrowUp01, null, Modifier.size(12.dp), tint = color)
        Text(stringResource(R.string.chat_message_turn_collapse_action), color = color)
    }
}

private fun purposeResource(purpose: String): Int = when (purpose) {
    UsagePurpose.MAIN.name -> R.string.chat_message_usage_purpose_main
    UsagePurpose.TOOL_LOOP.name -> R.string.chat_message_usage_purpose_tool_loop
    UsagePurpose.COMPACTION.name -> R.string.chat_message_usage_purpose_compaction
    UsagePurpose.HANDOFF.name -> R.string.chat_message_usage_purpose_handoff
    UsagePurpose.MEMORY_EXTRACT.name -> R.string.chat_message_usage_purpose_memory_extract
    UsagePurpose.SUBAGENT.name -> R.string.chat_message_usage_purpose_subagent
    UsagePurpose.CRON.name -> R.string.chat_message_usage_purpose_cron
    UsagePurpose.WORKFLOW.name -> R.string.chat_message_usage_purpose_workflow
    UsagePurpose.SKILL_TEST.name -> R.string.chat_message_usage_purpose_skill_test
    UsagePurpose.TRANSLATION.name -> R.string.chat_message_usage_purpose_translation
    else -> R.string.chat_message_usage_purpose_unknown
}

private fun Long.tokenLabel(): String {
    if (this !in 0..Int.MAX_VALUE.toLong()) return toString()
    return toInt().formatNumber()
}

@Composable
internal fun UsageCoverageHint(running: Boolean) {
    val label = if (running) R.string.chat_usage_coverage_running else R.string.chat_usage_coverage_done
    Text(
        stringResource(label),
        Modifier.padding(top = 4.dp, bottom = 2.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
