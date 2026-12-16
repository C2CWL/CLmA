package com.clma.app.ui.components.message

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
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.ContextCompactionPresentation
import com.clma.app.data.usage.TurnFooter
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.pages.chat.CHAT_WALLPAPER_HAZE_KEY

@Composable
fun ChatMessageNerdLine(
    message: UIMessage,
    turnFooter: TurnFooter? = null,
    modifier: Modifier = Modifier,
    photoShown: Boolean = false,
    hazeState: HazeState? = null,
    chip: Boolean = false,
    traceBotId: String? = null,
    showFinishTime: Boolean = true,
) {
    val enabled = LocalSettings.current.displaySetting.showTokenUsage
    val time = if (showFinishTime) chatMessageTimeText(message) else null
    val canTrace = traceBotId != null && enabled && turnFooter?.running == false
    var tracing by remember(traceBotId, message.id) { mutableStateOf(false) }
    if (canTrace && tracing && traceBotId != null) {
        ChatTurnTraceDialog(traceBotId, messageId = message.id.toString()) { tracing = false }
    }

    if (!enabled || turnFooter == null) {
        if (chip && time != null) {
            Text(
                time,
                modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
            )
        }
        return
    }

    val openTrace: (() -> Unit)? = if (canTrace) ({ tracing = true }) else null
    if (chip) {
        val tools = message.parts.filterIsInstance<UIMessagePart.Tool>()
        ModernTurnUsageChip(
            footer = turnFooter,
            finishTime = time,
            photoShown = photoShown,
            hazeState = hazeState,
            modifier = modifier,
            onShowTrace = openTrace,
            messageModelId = message.modelId,
            compactionTools = tools.filter(ContextCompactionPresentation::isDisplayTool),
        )
    } else {
        if (openTrace != null) {
            TextButton(onClick = openTrace) { Text(stringResource(R.string.bot_doctor_trace)) }
        }
        ClassicUsage(turnFooter, modifier, photoShown, hazeState)
    }
}

@Composable
private fun ClassicUsage(footer: TurnFooter, modifier: Modifier, photo: Boolean, haze: HazeState?) {
    val style = usageLineStyle(photo, sdkInt = com.clma.app.powersave.rememberBlurSdkInt(), hasHazeState = haze != null)
    val base = when (style.ink) {
        UsageLineInk.ON_SURFACE -> MaterialTheme.colorScheme.onSurface
        UsageLineInk.SECONDARY -> MaterialTheme.colorScheme.secondary
    }
    val ink = base.copy(alpha = style.inkAlpha)
    ProvideTextStyle(MaterialTheme.typography.labelSmall.copy(color = ink)) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            UsageBackdrop(style, haze) { padded ->
                val placement = if (padded) modifier.padding(horizontal = 6.dp, vertical = 2.dp) else modifier
                TurnUsageLine(footer, placement)
            }
        }
    }
}

@Composable
private fun UsageBackdrop(style: UsageLineStyle, haze: HazeState?, content: @Composable (Boolean) -> Unit) {
    val frost = style.frost
    val alpha = style.plateAlpha
    val shape = RoundedCornerShape(12.dp)
    when {
        frost != null && haze != null -> {
            val background = MaterialTheme.colorScheme.background
            val overlay = MaterialTheme.colorScheme.surface.copy(alpha = frost.tintAlpha)
            val blur = remember(background, overlay, frost.blurRadiusDp) {
                HazeBlurStyle {
                    backgroundColor(background)
                    blurRadius(frost.blurRadiusDp.dp)
                    colorEffects(listOf(HazeColorEffect.tint(overlay)))
                }
            }
            Box(
                Modifier.clip(shape).hazeBlur(
                    input = HazeInput.Sources(haze, selection = WallpaperOnlySelection),
                    style = blur,
                ),
            ) { content(true) }
        }
        alpha != null -> Surface(shape = shape, color = MaterialTheme.colorScheme.surface.copy(alpha = alpha)) {
            content(true)
        }
        else -> content(false)
    }
}

internal val WallpaperOnlySelection: HazeSourceSelection =
    HazeSourceSelection.All.where { source -> source.key == CHAT_WALLPAPER_HAZE_KEY }

@VisibleForTesting
internal fun formatCost(cost: Double): String {
    val amount = java.math.BigDecimal(cost).setScale(6, java.math.RoundingMode.HALF_UP)
    return when {
        cost > 0.0 && amount.signum() == 0 -> "<$0.000001"
        else -> "$" + amount.stripTrailingZeros().toPlainString()
    }
}

@Composable
fun StatsItem(
    icon: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val spacing = Arrangement.spacedBy(1.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacing,
    ) {
        icon()
        content()
    }
}
