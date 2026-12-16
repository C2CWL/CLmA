package com.clma.app.ui.components.message

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.datetime.toJavaLocalDateTime
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.isEmptyUIMessage
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.hugeicons.stroke.StopCircle
import me.rerere.hugeicons.stroke.Translate
import me.rerere.hugeicons.stroke.VolumeHigh
import com.clma.app.R
import com.clma.app.data.model.MessageNode
import com.clma.app.ui.components.ui.FrostedPlateSpec
import com.clma.app.ui.components.ui.RikkaConfirmDialog
import com.clma.app.ui.components.ui.frostedPlate
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.context.LocalTTSState
import com.clma.app.utils.copyMessageToClipboard
import com.clma.app.utils.extractQuotedContentAsText
import com.clma.app.utils.removeBracketedContent
import com.clma.app.utils.toMessageTimeString
import java.util.Locale

@Composable
fun ColumnScope.ChatMessageActionButtons(
    message: UIMessage,
    node: MessageNode,
    onUpdate: (MessageNode) -> Unit,
    onRegenerate: () -> Unit,
    onOpenActionSheet: () -> Unit,
    onTranslate: ((UIMessage, Locale) -> Unit)? = null,
    onClearTranslation: (UIMessage) -> Unit = {},
    photoShown: Boolean = false,
    hazeState: HazeState? = null,
    showTime: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val settings = LocalSettings.current
    var pendingDelete by remember { mutableStateOf(false) }
    var choosingLanguage by remember { mutableStateOf(false) }
    var confirmingRetry by remember { mutableStateOf(false) }
    LaunchedEffect(pendingDelete) {
        if (!pendingDelete) return@LaunchedEffect
        delay(3000)
        pendingDelete = false
    }

    val style = resolveActionsStyle(photoShown, hazeState)
    val palette = MaterialTheme.colorScheme
    val ink = if (style.onSurfaceInk) palette.onSurface else palette.onSurfaceVariant
    val background = style.backing(hazeState, timestamp = false)
    val fromUser = message.role == MessageRole.USER
    val controls: @Composable () -> Unit = {
        FlowRow(
            modifier = background,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val color = ink.copy(alpha = style.iconAlpha)
            ActionGlyph(HugeIcons.Copy01, R.string.copy, color) { context.copyMessageToClipboard(message) }
            ActionGlyph(HugeIcons.Refresh03, R.string.regenerate, color) {
                if (fromUser) confirmingRetry = true else onRegenerate()
            }
            if (message.role == MessageRole.ASSISTANT) {
                SpeechControl(message, color)
                if (onTranslate != null) {
                    ActionGlyph(HugeIcons.Translate, R.string.translate, color, explicitIndication = true) {
                        choosingLanguage = true
                    }
                }
            }
            ActionGlyph(HugeIcons.MoreVertical, R.string.more_options, color, explicitIndication = true) {
                onOpenActionSheet()
            }
            ChatMessageBranchSelector(node = node, color = color, onUpdate = onUpdate)
        }
    }

    if (!fromUser && !showTime && trailing != null) {
        MessageActionFooter(actions = controls, usage = trailing)
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (fromUser) Spacer(Modifier.weight(1f))
            controls()
            if (!fromUser) Spacer(Modifier.weight(1f))
            trailing?.invoke()
            if (showTime && settings.displaySetting.showDateTimeInMessage && !message.parts.isEmptyUIMessage()) {
                val plate = style.backing(hazeState, timestamp = true)
                TimeLabel(
                    message.timeLabel(settings.displaySetting.showMessageEndTime),
                    style.timeAlpha,
                    plate.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }

    if (choosingLanguage && onTranslate != null) {
        LanguageSelectionDialog(
            onLanguageSelected = {
                choosingLanguage = false
                onTranslate(message, it)
            },
            onClearTranslation = {
                choosingLanguage = false
                onClearTranslation(message)
            },
            onDismissRequest = { choosingLanguage = false },
        )
    }
    RikkaConfirmDialog(
        show = confirmingRetry,
        title = stringResource(R.string.regenerate),
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            confirmingRetry = false
            onRegenerate()
        },
        onDismiss = { confirmingRetry = false },
        text = { Text(stringResource(R.string.regenerate_confirm_message)) },
    )
}

@Composable
private fun ActionGlyph(
    glyph: ImageVector,
    label: Int,
    color: Color,
    explicitIndication: Boolean = false,
    enabled: Boolean = true,
    click: () -> Unit,
) {
    val circle = Modifier.clip(CircleShape)
    val button = if (explicitIndication) {
        circle.clickable(
            enabled = enabled,
            interactionSource = remember { MutableInteractionSource() },
            indication = LocalIndication.current,
            onClick = click,
        )
    } else {
        circle.clickable(onClick = click)
    }
    Icon(
        imageVector = glyph,
        contentDescription = stringResource(label),
        modifier = button.padding(8.dp).size(16.dp),
        tint = if (enabled) color else color.copy(alpha = 0.38f),
    )
}

@Composable
private fun SpeechControl(message: UIMessage, color: Color) {
    val player = LocalTTSState.current
    val settings = LocalSettings.current
    val speaking by player.isSpeaking.collectAsStateWithLifecycle()
    val available by player.isAvailable.collectAsStateWithLifecycle()
    ActionGlyph(
        if (speaking) HugeIcons.StopCircle else HugeIcons.VolumeHigh,
        R.string.tts,
        color,
        explicitIndication = true,
        enabled = available,
    ) {
        if (speaking) {
            player.stop()
        } else {
            val raw = message.toText()
            val display = settings.displaySetting
            player.speak(messageSpeechText(raw, display.ttsOnlyReadQuoted, display.ttsOnlyReadOutsideBrackets))
        }
    }
}

internal fun messageSpeechText(raw: String, quotesOnly: Boolean, omitBrackets: Boolean): String {
    val selected = if (quotesOnly) raw.extractQuotedContentAsText() ?: raw else raw
    if (!omitBrackets) return selected
    return selected.removeBracketedContent() ?: selected
}

@Composable
private fun resolveActionsStyle(photo: Boolean, haze: HazeState?) = messageActionsStyle(
    photo, sdkInt = com.clma.app.powersave.rememberBlurSdkInt(), hasHazeState = haze != null,
)

@Composable
private fun MessageActionsStyle.backing(haze: HazeState?, timestamp: Boolean): Modifier {
    val shape = RoundedCornerShape(16.dp)
    if (frost != null && haze != null) {
        return Modifier.frostedPlate(
            hazeState = haze,
            shape = shape,
            spec = FrostedPlateSpec(tintAlpha = frost.tintAlpha, blurRadiusDp = frost.blurRadiusDp),
            selection = WallpaperOnlySelection,
        )
    }
    val fill = when {
        plateAlpha != null -> MaterialTheme.colorScheme.surface.copy(alpha = plateAlpha)
        timestamp -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> return Modifier
    }
    return Modifier.clip(shape).background(fill)
}

@Composable
fun chatMessageTimeText(message: UIMessage): String? {
    val preferences = LocalSettings.current.displaySetting
    return if (preferences.showDateTimeInMessage) message.timeLabel(preferences.showMessageEndTime) else null
}

@Composable
fun ChatMessageTimestamp(
    message: UIMessage,
    photoShown: Boolean = false,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier,
) {
    val display = LocalSettings.current.displaySetting
    if (!display.showDateTimeInMessage) return
    val style = resolveActionsStyle(photoShown, hazeState)
    TimeLabel(message.timeLabel(display.showMessageEndTime), style.timeAlpha, modifier)
}

private fun UIMessage.timeLabel(preferEndTime: Boolean): String {
    val time = if (preferEndTime) finishedAt ?: createdAt else createdAt
    return time.toJavaLocalDateTime().toMessageTimeString()
}

@Composable
private fun TimeLabel(value: String, alpha: Float, modifier: Modifier) {
    Text(
        value,
        modifier,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
        maxLines = 1,
    )
}
