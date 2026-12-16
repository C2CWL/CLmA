package com.clma.app.ui.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.ui.context.LocalTTSState
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.hooks.CustomTtsState
import com.clma.tts.model.PlaybackState
import com.clma.tts.model.PlaybackStatus
import com.dokar.sonner.ToastType
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Forward02
import me.rerere.hugeicons.stroke.Pause
import me.rerere.hugeicons.stroke.Play

private val SPEED_STEPS = listOf(0.8f, 1.0f, 1.2f, 1.5f)

/** Next speed in the cycle 0.8 -> 1.0 -> 1.2 -> 1.5 -> 0.8; unknown speeds go back to 1.0. */
internal fun nextTtsSpeed(speed: Float): Float {
    val i = SPEED_STEPS.indexOf(speed)
    return if (i < 0) 1.0f else SPEED_STEPS[(i + 1) % SPEED_STEPS.size]
}

/**
 * Floating TTS playback controls. Appears when speech starts and stays until the user closes it.
 * TTS errors are shown as error toasts. Play/pause, stop, speed and +5s are available; speed and
 * fast forward are hidden until expanded.
 */
@Composable
fun TTSController() {
    val tts = LocalTTSState.current
    val toaster = LocalToaster.current

    val speaking by tts.isSpeaking.collectAsStateWithLifecycle()
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(tts, toaster) {
        tts.error.collect { message ->
            if (message != null) toaster.show(message = message, type = ToastType.Error)
        }
    }

    LaunchedEffect(speaking) {
        if (speaking) visible = true
    }

    FloatingWindow(tag = "tts_controller", visibility = visible) {
        val playback by tts.playbackState.collectAsStateWithLifecycle()
        var expanded by remember { mutableStateOf(false) }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 4.dp,
            modifier = Modifier.padding(8.dp),
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayPauseButton(playbackState = playback, ttsState = tts)
                IconButton(onClick = {
                    tts.stop()
                    visible = false
                }) {
                    Icon(
                        imageVector = HugeIcons.Cancel01,
                        contentDescription = stringResource(R.string.accessibility_tts_close),
                    )
                }
                AnimatedVisibility(expanded) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SpeedButton(playback, tts)
                        FastForwardButton(ttsState = tts)
                    }
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) HugeIcons.ArrowLeft01 else HugeIcons.ArrowRight01,
                        contentDescription = stringResource(
                            if (expanded) R.string.accessibility_tts_collapse else R.string.accessibility_tts_expand
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun FastForwardButton(ttsState: CustomTtsState) {
    IconButton(onClick = { ttsState.fastForward(5000) }) {
        Icon(
            imageVector = HugeIcons.Forward02,
            contentDescription = stringResource(R.string.accessibility_tts_fast_forward),
        )
    }
}

@Composable
private fun PlayPauseButton(
    playbackState: PlaybackState,
    ttsState: CustomTtsState
) {
    val status = playbackState.status
    val playing = status == PlaybackStatus.Playing
    FilledTonalIconButton(
        onClick = { if (playing) ttsState.pause() else ttsState.resume() },
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Icon(
            imageVector = if (playing) HugeIcons.Pause else HugeIcons.Play,
            contentDescription = null,
        )
        val showRings = status == PlaybackStatus.Playing ||
            status == PlaybackStatus.Buffering ||
            status == PlaybackStatus.Paused
        if (showRings) {
            CircularProgressIndicator(
                progress = {
                    if (playing) playbackState.positionMs.toFloat() / playbackState.durationMs else 0f
                },
                color = MaterialTheme.colorScheme.tertiary,
                strokeWidth = 2.dp,
                trackColor = Color.Transparent,
            )
            CircularProgressIndicator(
                progress = {
                    if (playing) playbackState.currentChunkIndex.toFloat() / playbackState.totalChunks else 0f
                },
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(2.dp),
                strokeWidth = 2.dp,
                trackColor = Color.Transparent,
            )
        }
    }
}

@Composable
private fun SpeedButton(
    playbackState: PlaybackState,
    ttsState: CustomTtsState
) {
    TextButton(onClick = { ttsState.setSpeed(nextTtsSpeed(playbackState.speed)) }) {
        Text(text = "x${"%.1f".format(playbackState.speed)}")
    }
}
