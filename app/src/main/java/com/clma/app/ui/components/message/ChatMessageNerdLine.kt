package com.clma.app.ui.components.message

import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeSourceSelection
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import com.clma.ai.ui.UIMessage
import com.clma.app.R
import com.clma.app.ui.pages.bot.BotTraceDialog
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.ContextCompactionPresentation
import com.clma.app.data.usage.TurnFooter
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.pages.chat.CHAT_WALLPAPER_HAZE_KEY

/**
 * 显示消息的技术统计信息（如 token 使用量）。
 *
 * D6 — this is now the **only** footer: the ledger-backed [TurnFooter] replaces the old
 * `message.usage` widget that used to render alongside it (the two coexisted, and which one you
 * saw depended on whether the turn's ledger row had landed yet). The ledger view is the honest
 * one for a multi-call turn, so the fallback was dropped rather than kept in parallel; while a
 * turn is still generating and its first row has not landed, the widget itself shows
 * “counting…” instead of a second, differently-shaped line.
 */
@Composable
fun ChatMessageNerdLine(
    message: UIMessage,
    turnFooter: TurnFooter? = null,
    modifier: Modifier = Modifier,
    photoShown: Boolean = false,
    hazeState: HazeState? = null,
    // 现代布局：操作栏右端紧凑用量小方块（点开弹出本回合用量）；无用量时只显示结束时间。
    chip: Boolean = false,
    traceBotId: String? = null,
    showFinishTime: Boolean = true,
) {
    val settings = LocalSettings.current.displaySetting
    val finishTime = if (showFinishTime) chatMessageTimeText(message) else null
    val showTrace = traceBotId != null && settings.showTokenUsage && turnFooter?.running == false
    var traceOpen by remember(traceBotId, message.id) { mutableStateOf(false) }
    if (showTrace && traceOpen && traceBotId != null) {
        BotTraceDialog(traceBotId, messageId = message.id.toString()) { traceOpen = false }
    }

    // Modern layout: compact chip (+ optional popover). Show finish time even when token usage
    // is off or the ledger has not landed yet.
    if (chip) {
        if (settings.showTokenUsage && turnFooter != null) {
            ModernTurnUsageChip(
                footer = turnFooter,
                finishTime = finishTime,
                photoShown = photoShown,
                hazeState = hazeState,
                modifier = modifier,
                onShowTrace = if (showTrace) ({ traceOpen = true }) else null,
                messageModelId = message.modelId,
                compactionTools = message.parts.filterIsInstance<UIMessagePart.Tool>()
                    .filter(ContextCompactionPresentation::isDisplayTool),
            )
        } else if (finishTime != null) {
            Text(
                text = finishTime,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                modifier = modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        return
    }

    // A user message has no turn footer; when the ledger has nothing to say and the turn is not
    // running there is simply nothing to draw.
    if (!settings.showTokenUsage || turnFooter == null) return

    if (showTrace) {
        TextButton(onClick = { traceOpen = true }) { Text(stringResource(R.string.bot_doctor_trace)) }
    }

    // Frosted only where Haze blurs for real (API 31+) and the page gave us its haze state.
    val style = usageLineStyle(photoShown, sdkInt = Build.VERSION.SDK_INT, hasHazeState = hazeState != null)
    val ink = when (style.ink) {
        UsageLineInk.ON_SURFACE -> MaterialTheme.colorScheme.onSurface
        UsageLineInk.SECONDARY -> MaterialTheme.colorScheme.secondary
    }
    val color = ink.copy(alpha = style.inkAlpha)

    ProvideTextStyle(MaterialTheme.typography.labelSmall.copy(color = color)) {
        CompositionLocalProvider(LocalContentColor provides color) {
            val plateAlpha = style.plateAlpha
            val frost = style.frost
            if (frost != null && hazeState != null) {
                val shape = RoundedCornerShape(12.dp)
                val backdrop = MaterialTheme.colorScheme.background
                val tint = MaterialTheme.colorScheme.surface.copy(alpha = frost.tintAlpha)
                val blurStyle = remember(backdrop, tint, frost.blurRadiusDp) {
                    HazeBlurStyle {
                        backgroundColor(backdrop)
                        blurRadius(frost.blurRadiusDp.dp)
                        colorEffects(listOf(HazeColorEffect.tint(tint)))
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(shape)
                        .hazeBlur(
                            input = HazeInput.Sources(hazeState, selection = WallpaperOnlySelection),
                            style = blurStyle,
                        ),
                ) {
                    TurnUsageLine(
                        footer = turnFooter,
                        modifier = modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            } else if (plateAlpha != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = plateAlpha),
                ) {
                    TurnUsageLine(
                        footer = turnFooter,
                        modifier = modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            } else {
                TurnUsageLine(footer = turnFooter, modifier = modifier)
            }
        }
    }
}

/**
 * Only the wallpaper source. The message list is a source of the same state and an ancestor of
 * this line; selecting it would blur other messages and feed the effect into itself.
 * Kept as one instance so [HazeInput.Sources] stays equal across recompositions.
 */
internal val WallpaperOnlySelection: HazeSourceSelection =
    HazeSourceSelection.All.where { it.key == CHAT_WALLPAPER_HAZE_KEY }

// Generation cost is often a tiny fraction of a cent, so a fixed decimal count would show
// "$0.0000". Render up to 6 decimals and trim trailing zeros (e.g. "$0.0123", "$0.000045").
// A positive cost smaller than 1e-6 would round to zero at 6dp and read as "$0" (free), which
// is misleading; clamp those to a "<$0.000001" form so a real charge never displays as free.
@VisibleForTesting
internal fun formatCost(cost: Double): String {
    val rounded = java.math.BigDecimal(cost)
        .setScale(6, java.math.RoundingMode.HALF_UP)
    if (cost > 0.0 && rounded.signum() == 0) {
        return "<$0.000001"
    }
    val s = rounded.stripTrailingZeros().toPlainString()
    return "$" + s
}

@Composable
fun StatsItem(
    icon: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        icon()
        content()
    }
}
