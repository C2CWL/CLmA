package com.clma.app.ui.components.message

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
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
) {
    val settings = LocalSettings.current.displaySetting
    val entries = messageTimeline(message, settings.showDateTimeInMessage, settings.showMessageEndTime, loading)
    if (entries.isEmpty()) return

    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        entries.forEach { entry ->
            val label = when (entry.kind) {
                MessageTimeKind.SENT -> R.string.chat_message_time_sent
                MessageTimeKind.STARTED -> R.string.chat_message_time_started
                MessageTimeKind.FINISHED -> R.string.chat_message_time_finished
            }
            MessageTimeLabel(
                text = stringResource(label, entry.time.toJavaLocalDateTime().toMessageTimeString()),
                photoShown = photoShown,
            )
        }
    }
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
