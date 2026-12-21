package com.clma.app.ui.components.message

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.clma.ai.ui.UIMessagePart
import com.clma.app.ui.components.message.tools.ContextCompactionUsageDetail
import com.clma.app.R
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.getEffectiveContextLength
import com.clma.app.data.usage.TurnFooter
import com.clma.app.data.usage.TurnUsageView
import com.clma.app.data.usage.UsageCallView
import com.clma.app.ui.components.ui.FrostedPlateSpec
import com.clma.app.ui.components.ui.frostedPlate
import com.clma.app.ui.components.ui.modernTonal
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.pages.chat.compactTokenCountText
import com.clma.app.ui.pages.chat.isChineseLocale
import com.clma.app.ui.pages.chat.isTraditionalChineseLocale
import com.clma.app.utils.formatNumber
import com.clma.app.utils.toFixed
import dev.chrisbanes.haze.HazeState
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.CoinsDollar
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.ArrowDown01
import kotlin.math.roundToInt
import kotlin.uuid.Uuid
import kotlinx.coroutines.delay
import java.text.NumberFormat

private val UsageChipCorner = RoundedCornerShape(10.dp)

/**
 * Modern-layout reply footer: a compact tonal chip (finish time + total tokens) on the action
 * row. Tap opens an anchored 「本回合用量」 popover with grouped metrics and an untruncated, scrollable per-call list. Wallpaper uses the same frost/plate treatment as [ChatMessageNerdLine]; the
 * popover stays an opaque elevated surface so text stays readable over a photo.
 */
@Composable
internal fun ModernTurnUsageChip(
    footer: TurnFooter,
    finishTime: String?,
    photoShown: Boolean = false,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier,
    onShowTrace: (() -> Unit)? = null,
    messageModelId: Uuid? = null,
    compactionTools: List<UIMessagePart.Tool> = emptyList(),
) {
    val usage = footer.usage
    if (usage == null) {
        // No ledger yet: show finish time alone (or “counting…” while the turn runs). No action.
        val pending = footer.running
        val label = when {
            finishTime != null -> finishTime
            pending -> stringResource(R.string.chat_message_turn_pending)
            else -> null
        } ?: return
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            maxLines = 1,
            modifier = modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
        return
    }

    var expanded by remember { mutableStateOf(false) }
    var traceAfterClose by remember { mutableStateOf(false) }
    var anchorInWindow by remember { mutableStateOf<Rect?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val total = usage.inputTokens + usage.outputTokens
    val totalText = compactTokenCountText(
        usedTokens = total,
        chinese = isChineseLocale(locale),
        traditional = isTraditionalChineseLocale(locale),
    )
    val style = usageLineStyle(photoShown, sdkInt = com.clma.app.powersave.rememberBlurSdkInt(), hasHazeState = hazeState != null)
    val ink = when (style.ink) {
        UsageLineInk.ON_SURFACE -> MaterialTheme.colorScheme.onSurface
        UsageLineInk.SECONDARY -> MaterialTheme.colorScheme.onSurfaceVariant
    }.copy(alpha = if (photoShown) style.inkAlpha else 0.85f)

    Box(modifier = modifier.onGloballyPositioned { anchorInWindow = it.boundsInWindow() }) {
        UsageChipSurface(
            photoShown = photoShown,
            style = style,
            hazeState = hazeState,
            onClick = { traceAfterClose = false; expanded = !expanded },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                if (finishTime != null) {
                    Text(
                        text = finishTime,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = ink,
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 1.dp, height = 11.dp)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
                    )
                }
                Icon(
                    imageVector = HugeIcons.CoinsDollar,
                    contentDescription = stringResource(R.string.chat_message_turn_tokens_a11y),
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = totalText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }

        UsageCardPopup(
            expanded = expanded,
            anchorInWindow = { anchorInWindow },
            onDismiss = { expanded = false },
            onClosed = {
                if (traceAfterClose) {
                    traceAfterClose = false
                    onShowTrace?.invoke()
                }
            },
        ) {
            TurnUsagePopoverContent(
                usage = usage,
                footer = footer,
                messageModelId = messageModelId,
                compactionTools = compactionTools,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (onShowTrace != null) {
                UsageDivider(Modifier.padding(horizontal = 13.dp))
                TextButton(onClick = {
                    traceAfterClose = true
                    expanded = false
                }) { Text(stringResource(R.string.bot_doctor_trace)) }
            }
        }
    }
}

@Composable
private fun UsageChipSurface(
    photoShown: Boolean,
    style: UsageLineStyle,
    hazeState: HazeState?,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val frost = style.frost
    val plateAlpha = style.plateAlpha
    when {
        frost != null && hazeState != null -> {
            Box(
                modifier = Modifier
                    .frostedPlate(
                        hazeState = hazeState,
                        shape = UsageChipCorner,
                        spec = FrostedPlateSpec(tintAlpha = frost.tintAlpha, blurRadiusDp = frost.blurRadiusDp),
                        selection = WallpaperOnlySelection,
                    )
                    .clip(UsageChipCorner)
                    .clickable(onClick = onClick),
            ) { content() }
        }
        plateAlpha != null -> {
            Surface(
                onClick = onClick,
                shape = UsageChipCorner,
                color = MaterialTheme.colorScheme.surface.copy(alpha = plateAlpha),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) { content() }
        }
        else -> {
            Surface(
                onClick = onClick,
                shape = UsageChipCorner,
                color = modernTonal(),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) { content() }
        }
    }
}

@Composable
private fun TurnUsagePopoverContent(
    usage: TurnUsageView,
    footer: TurnFooter,
    messageModelId: Uuid?,
    compactionTools: List<UIMessagePart.Tool>,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val colors = MaterialTheme.colorScheme
    val parts = remember(usage.calls) { usageCardInput(usage.calls) }
    val details = remember(usage.calls) { usageCardCallDetails(usage.calls) }
    var expandedGroups by remember(footer.startedAtMs) { mutableStateOf(emptySet<Int>()) }
    var otherExpanded by remember { mutableStateOf(false) }
    val reasoning = remember(usage.calls) {
        usage.calls.sumOf { (it.reasoningTokens ?: 0).coerceIn(0, it.outputTokens.coerceAtLeast(0)).toLong() }
    }
    val settings = LocalSettings.current
    val model = settings.findModelById(messageModelId)
    val window = model?.let { settings.getEffectiveContextLength(it) }?.takeIf { it > 0 }
    val contextTokens = model?.let { usageCardLastContext(usage.calls, it.modelId) }
    val elapsed = formatTurnElapsed(footer) ?: stringResource(R.string.chat_message_turn_value_na)
    val speed = usage.tokensPerSecond?.let { "${it.toFixed(1)} tok/s" }
        ?: stringResource(R.string.chat_message_turn_value_na)
    val cost = turnCostText(usage.providerCostUsd, usage.costMicros)
    val segments = listOf(
        parts.hits to colors.primary,
        parts.writes to colors.tertiary,
        parts.uncached to colors.onSurfaceVariant.copy(alpha = 0.46f),
        parts.unknown to colors.outlineVariant,
    )
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        item {
            Surface(shape = RoundedCornerShape(12.dp), color = colors.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        stringResource(R.string.chat_message_turn_usage_title),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        stringResource(R.string.chat_message_turn_summary_total),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        stringResource(R.string.chat_message_turn_value_tokens, number.format(usage.inputTokens + usage.outputTokens)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        if (footer.interjectionTimesMs.isNotEmpty()) {
            item { TurnInterjectionDetails(footer.interjectionTimesMs) }
        }
        item {
            if (window != null && contextTokens != null) {
                val percent = (contextTokens * 100.0 / window).roundToInt()
                Text(
                    stringResource(
                        R.string.chat_message_turn_context,
                        percent,
                        compactTokenCountText(window.toLong(), isChineseLocale(locale), isTraditionalChineseLocale(locale)),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                )
            }
        }
        item { UsageDivider() }
        item {
            UsageMetric(stringResource(R.string.chat_message_turn_grid_input), number.format(usage.inputTokens), prominent = true)
            if (parts.hasCacheReport) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 5.dp)
                        .height(5.dp).clip(CircleShape).background(colors.outlineVariant),
                ) {
                    segments.forEach { (value, shade) ->
                        if (value > 0) Box(Modifier.weight(value.toFloat()).height(5.dp).background(shade))
                    }
                }
                if (parts.hitPercent != null) {
                    UsageMetric(
                        stringResource(R.string.chat_message_turn_cache_hit_percent, parts.hitPercent),
                        number.format(parts.hits),
                        mark = colors.primary,
                    )
                }
                if (parts.writes > 0) UsageMetric(
                    stringResource(R.string.chat_message_turn_cache_write), number.format(parts.writes), mark = colors.tertiary,
                )
                if (parts.uncached > 0 || parts.unknown == 0L) UsageMetric(
                    stringResource(R.string.chat_message_turn_cache_miss), number.format(parts.uncached),
                    mark = colors.onSurfaceVariant.copy(alpha = 0.46f),
                )
                if (parts.unknown > 0) UsageMetric(
                    stringResource(R.string.chat_message_turn_cache_unreported), number.format(parts.unknown), mark = colors.outlineVariant,
                )
            } else {
                UsageMetric(stringResource(R.string.chat_message_turn_grid_cache), stringResource(R.string.chat_message_turn_cache_unknown))
            }
        }
        item {
            UsageMetric(stringResource(R.string.chat_message_turn_grid_output), number.format(usage.outputTokens), prominent = true)
            if (reasoning > 0) {
                UsageMetric(stringResource(R.string.chat_message_turn_reasoning), number.format(reasoning), mark = colors.tertiary)
            }
        }
        item { UsageDivider() }
        item {
            UsageMetric(stringResource(R.string.chat_usage_reported_calls), number.format(usage.callCount))
            footer.firstOutputMs?.let {
                UsageMetric(stringResource(R.string.chat_usage_first_output_turn), formatElapsedMs(it))
            }
            UsageMetric(stringResource(R.string.chat_message_turn_grid_elapsed), elapsed)
            UsageMetric(stringResource(R.string.chat_message_turn_grid_speed), speed)
            if (cost != null) UsageMetric(stringResource(R.string.chat_message_turn_grid_cost), cost, prominent = true)
            UsageCoverageHint(footer.running)
        }
        if (compactionTools.isNotEmpty()) {
            item { UsageDivider() }
            item {
                Text(
                    stringResource(R.string.context_compaction_usage_header),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                compactionTools.forEach { ContextCompactionUsageDetail(it) }
            }
        }
        if (details.groups.isNotEmpty() || details.other.isNotEmpty()) {
            details.groups.forEachIndexed { index, group ->
                item { UsageDivider() }
                if (details.groups.size > 1) {
                    item(key = "group-$index") {
                        UsageMetric(
                            stringResource(R.string.chat_usage_chat_group, index + 1),
                            stringResource(R.string.chat_message_turn_value_tokens, number.format(group.tokens)),
                            prominent = true,
                        )
                    }
                }
                group.opening?.let { call ->
                    item(key = "opening-$index") {
                        UsageCallSummaryRow(call, titleOverride = stringResource(R.string.chat_usage_call_opening))
                    }
                }
                val tools = group.toolContinuations
                if (tools.isNotEmpty()) {
                    val expanded = index in expandedGroups
                    item(key = "tools-toggle-$index") {
                        UsageCallGroupHeader(
                            title = pluralStringResource(R.plurals.chat_usage_tool_continuations, tools.size, tools.size),
                            expanded = expanded,
                            onToggle = {
                                expandedGroups = if (expanded) expandedGroups - index else expandedGroups + index
                            },
                        )
                    }
                    if (expanded) items(tools) { call -> UsageCallSummaryRow(call) }
                }
            }
            if (details.other.isNotEmpty()) {
                item { UsageDivider() }
                item(key = "other-toggle") {
                    UsageCallGroupHeader(
                        title = pluralStringResource(R.plurals.chat_usage_other_calls, details.other.size, details.other.size),
                        expanded = otherExpanded,
                        onToggle = { otherExpanded = !otherExpanded },
                    )
                }
                if (otherExpanded) items(details.other) { call -> UsageCallSummaryRow(call) }
            }
        }
    }
}

@Composable
private fun UsageMetric(label: String, value: String, prominent: Boolean = false, mark: Color? = null) {
    val colors = MaterialTheme.colorScheme
    val type = if (prominent) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        mark?.let { Box(Modifier.size(7.dp).clip(RoundedCornerShape(2.dp)).background(it)) }
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = type,
            color = if (prominent) colors.onSurface else colors.onSurfaceVariant,
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
            style = type.copy(fontFeatureSettings = "tnum"),
            fontWeight = if (prominent) FontWeight.SemiBold else FontWeight.Normal,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun UsageDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    )
}

@Composable
private fun UsageCallGroupHeader(title: String, expanded: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (expanded) R.string.chat_usage_group_expanded else R.string.chat_usage_group_collapsed)
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceContainer)
            .semantics { stateDescription = state }
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onToggle)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
        Icon(
            if (expanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun UsageCallSummaryRow(call: UsageCallView, titleOverride: String? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Text(titleOverride ?: stringResource(usagePurposeLabelRes(call.purpose)), style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
            call.modelKey?.takeIf { it.isNotBlank() }?.let { model ->
                Text(model, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            val cacheText = if (!call.cachedTokensReported) {
                stringResource(R.string.chat_message_turn_cache_unknown)
            } else if (call.inputTokens > 0) {
                val locale = LocalConfiguration.current.locales[0]
                val percent = remember(locale) {
                    NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 }
                }
                val hit = call.cachedTokens.coerceIn(0, call.inputTokens)
                stringResource(
                    R.string.chat_usage_call_cache_with_percent, hit.formatNumber(),
                    percent.format(hit.toDouble() / call.inputTokens.toDouble()),
                )
            } else {
                stringResource(R.string.chat_message_turn_call_cache, call.cachedTokens.formatNumber())
            }
            Text(cacheText, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(
                stringResource(R.string.chat_usage_call_input, call.inputTokens.formatNumber()),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurface,
                textAlign = TextAlign.End,
            )
            Text(
                stringResource(R.string.chat_usage_call_output, call.outputTokens.formatNumber()),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
            call.firstOutput?.elapsedMs?.let {
                Text(
                    stringResource(R.string.chat_usage_first_output_call, formatElapsedMs(it)),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            call.latencyMs?.let {
                Text(formatElapsedMs(it), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun formatTurnElapsed(footer: TurnFooter): String? {
    if (footer.finishedAtMs == null && !footer.running) return null
    var now by remember(footer.startedAtMs) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(footer.running, footer.finishedAtMs) {
        while (footer.running && footer.finishedAtMs == null) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val endMs = footer.finishedAtMs ?: now
    return formatElapsedMs((endMs - footer.startedAtMs).coerceAtLeast(0L))
}

private fun formatElapsedMs(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    return if (minutes <= 0L) {
        (ms / 1000.0).toFixed(1) + "s"
    } else {
        val seconds = totalSeconds % 60
        "${minutes}m ${seconds.toString().padStart(2, '0')}s"
    }
}

private fun usagePurposeLabelRes(purpose: String): Int = when (purpose) {
    com.clma.app.data.usage.UsagePurpose.MAIN.name -> R.string.chat_message_usage_purpose_main
    com.clma.app.data.usage.UsagePurpose.TOOL_LOOP.name -> R.string.chat_message_usage_purpose_tool_loop
    com.clma.app.data.usage.UsagePurpose.COMPACTION.name -> R.string.chat_message_usage_purpose_compaction
    com.clma.app.data.usage.UsagePurpose.HANDOFF.name -> R.string.chat_message_usage_purpose_handoff
    com.clma.app.data.usage.UsagePurpose.MEMORY_EXTRACT.name -> R.string.chat_message_usage_purpose_memory_extract
    com.clma.app.data.usage.UsagePurpose.SUBAGENT.name -> R.string.chat_message_usage_purpose_subagent
    com.clma.app.data.usage.UsagePurpose.CRON.name -> R.string.chat_message_usage_purpose_cron
    com.clma.app.data.usage.UsagePurpose.WORKFLOW.name -> R.string.chat_message_usage_purpose_workflow
    com.clma.app.data.usage.UsagePurpose.SKILL_TEST.name -> R.string.chat_message_usage_purpose_skill_test
    com.clma.app.data.usage.UsagePurpose.TRANSLATION.name -> R.string.chat_message_usage_purpose_translation
    else -> R.string.chat_message_usage_purpose_unknown
}

/** Same cost formatting as [TurnUsageLine]; kept here so the popover stays self-contained. */
private fun turnCostText(providerCostUsd: Double?, costMicros: Long?): String? {
    if (providerCostUsd != null && providerCostUsd > 0.0) return formatCost(providerCostUsd)
    if (costMicros != null && costMicros > 0L) return "~" + formatCost(costMicros / 1_000_000.0)
    return null
}

