package com.clma.app.ui.components.message

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import kotlinx.serialization.json.JsonPrimitive
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import com.clma.ai.ui.isEmptyUIMessage
import com.clma.app.R
import com.clma.app.ui.context.LocalSettings
import com.clma.app.utils.toMessageTimeString
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toJavaLocalDateTime

internal enum class MessageTimeKind { SENT, STARTED, FINISHED }

internal data class MessageTimeEntry(val kind: MessageTimeKind, val time: LocalDateTime)

internal fun messageTimeline(
    message: UIMessage,
    showTimes: Boolean,
    showEndTime: Boolean,
    loading: Boolean,
): List<MessageTimeEntry> {
    if (!showTimes || message.parts.isEmptyUIMessage()) return emptyList()
    return when (message.role) {
        MessageRole.USER -> listOf(MessageTimeEntry(MessageTimeKind.SENT, message.createdAt))
        MessageRole.ASSISTANT -> buildList {
            // createdAt marks message creation, which can come after the request was sent.
            // Old messages without an actual start timestamp must not show a made-up start.
            message.requestStartedAt?.let { add(MessageTimeEntry(MessageTimeKind.STARTED, it)) }
            if (showEndTime && !loading) {
                message.finishedAt?.let { add(MessageTimeEntry(MessageTimeKind.FINISHED, it)) }
            }
        }
        else -> emptyList()
    }
}

@Composable
internal fun ChatMessageTimeline(
    message: UIMessage,
    loading: Boolean,
    modifier: Modifier = Modifier,
    photoShown: Boolean = false,
    interjectionCount: Int = 0,
) {
    val settings = LocalSettings.current.displaySetting
    val entries = messageTimeline(message, settings.showDateTimeInMessage, settings.showMessageEndTime, loading)
    val showCount = settings.showDateTimeInMessage && interjectionCount > 0
    if (entries.isEmpty() && !showCount) return

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        itemVerticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        entries.firstOrNull()?.takeUnless { it.kind == MessageTimeKind.FINISHED }?.let {
            TimelineEntry(it, photoShown)
        }
        if (showCount) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                Text(
                    stringResource(R.string.chat_turn_interjections, interjectionCount),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        entries.lastOrNull()?.takeIf { it.kind == MessageTimeKind.FINISHED }?.let {
            TimelineEntry(it, photoShown)
        }
    }
}

@Composable
private fun TimelineEntry(entry: MessageTimeEntry, photoShown: Boolean) {
    val label = when (entry.kind) {
        MessageTimeKind.SENT -> R.string.chat_message_time_sent
        MessageTimeKind.STARTED -> R.string.chat_message_time_started
        MessageTimeKind.FINISHED -> R.string.chat_message_time_finished
    }
    MessageTimeLabel(stringResource(label, entry.time.toJavaLocalDateTime().toMessageTimeString()), photoShown)
}

@Composable
internal fun TurnInterjectionDetails(times: List<Long>) {
    if (times.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(12.dp), color = colors.tertiaryContainer) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.chat_turn_interjections, times.size), style = MaterialTheme.typography.labelMedium)
            if (LocalSettings.current.displaySetting.showDateTimeInMessage) {
                val zone = java.time.ZoneId.systemDefault()
                val clock = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss").withZone(zone)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    times.forEachIndexed { index, ms ->
                        val time = clock.format(java.time.Instant.ofEpochMilli(ms))
                        Text("#${index + 1}  $time", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun interjectionLabel(part: UIMessagePart.Text): String {
    val label = stringResource(R.string.chat_interjection_label)
    if (!LocalSettings.current.displaySetting.showDateTimeInMessage) return label
    val raw = (part.metadata?.get("clma.interjectionAt") as? JsonPrimitive)?.content ?: return label
    val time = runCatching { LocalDateTime.parse(raw) }.getOrNull() ?: return label
    return "$label  ·  ${time.toJavaLocalDateTime().toMessageTimeString()}"
}

@OptIn(ExperimentalTextApi::class)
@Composable
private fun MessageTimeLabel(text: String, photoShown: Boolean) {
    val style = MaterialTheme.typography.labelSmall
    if (!photoShown) {
        Text(text, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }

    // These glyphs sit directly over the wallpaper, whose local brightness can change while
    // scrolling. Outline the text itself instead of adding a chip or blurring the wallpaper.
    val ink = style.copy(fontWeight = FontWeight.Medium)
    val strokeWidth = with(LocalDensity.current) { 2.dp.toPx() }
    Box {
        Text(
            text = text,
            modifier = Modifier.clearAndSetSemantics {},
            style = ink.copy(drawStyle = Stroke(width = strokeWidth, join = StrokeJoin.Round)),
            color = Color.Black,
        )
        Text(text, style = ink, color = Color.White)
    }
}
