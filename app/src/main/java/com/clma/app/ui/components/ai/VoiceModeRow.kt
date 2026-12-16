package com.clma.app.ui.components.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.ui.pages.chat.VoicePhase
import com.clma.app.ui.pages.chat.VoiceSessionState
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Voice

/** Status string resource for the current voice phase, or null for no status line. */
private fun statusRes(state: VoiceSessionState): Int? {
    val queued = state.pendingReplies > 0
    return when (state.phase) {
        VoicePhase.Off -> null
        VoicePhase.Connecting -> R.string.chat_page_voice_connecting
        VoicePhase.Listening ->
            if (queued) R.string.chat_page_voice_listening_queued else R.string.chat_page_voice_listening
        VoicePhase.Transcribing ->
            if (state.botCall && queued) R.string.bot_voice_waiting else R.string.chat_page_voice_transcribing
        VoicePhase.Speaking -> R.string.chat_page_voice_speaking
        VoicePhase.Error -> R.string.chat_page_voice_paused
    }
}

/**
 * Row shown while voice mode is on: phase icon and status, retry (only after an error), end,
 * an optional progress announcement toggle for bot calls, the error text and the transcript.
 */
@Composable
internal fun VoiceModeRow(
    state: VoiceSessionState,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onToggleProgress: (() -> Unit)? = null,
) {
    val isError = state.phase == VoicePhase.Error
    val accent = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(HugeIcons.Voice, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.chat_page_voice_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                )
                val status = statusRes(state)
                Text(
                    text = if (status == null) "" else stringResource(status),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isError) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.chat_page_voice_retry)) }
            }
            TextButton(onClick = onStop) { Text(stringResource(R.string.chat_page_voice_end)) }
        }
        if (state.botCall && onToggleProgress != null && state.isActive) {
            TextButton(onClick = onToggleProgress) {
                Text(
                    stringResource(
                        if (state.announceProgress) R.string.bot_voice_progress_on else R.string.bot_voice_progress_off
                    )
                )
            }
        }
        val error = state.error
        if (isError && !error.isNullOrBlank()) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = accent)
        }
        if (state.transcript.isNotBlank()) {
            Text(
                text = state.transcript,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
