package com.clma.app.ui.components.ai

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.asr.ASRState
import com.clma.app.R
import com.clma.asr.ASRStatus
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Voice

private enum class VoiceFace { Microphone, Pulse, Meter }

private data class VoiceAppearance(val face: VoiceFace, val fill: Color, val ink: Color)

@Composable
private fun voiceAppearance(status: ASRStatus): VoiceAppearance {
    val palette = MaterialTheme.colorScheme
    return when (status) {
        ASRStatus.Idle -> VoiceAppearance(VoiceFace.Microphone, Color.Transparent, LocalContentColor.current)
        ASRStatus.Error -> VoiceAppearance(VoiceFace.Microphone, palette.errorContainer, palette.onErrorContainer)
        ASRStatus.Connecting -> VoiceAppearance(VoiceFace.Pulse, palette.secondaryContainer, palette.onSecondaryContainer)
        ASRStatus.Listening -> VoiceAppearance(VoiceFace.Meter, palette.primaryContainer, palette.onPrimaryContainer)
        ASRStatus.Stopping -> VoiceAppearance(VoiceFace.Meter, palette.tertiaryContainer, palette.onTertiaryContainer)
    }
}

@Composable
internal fun AsrButton(
    state: ASRState,
    onClick: () -> Unit,
) {
    val appearance = voiceAppearance(state.status)
    val fill by animateColorAsState(appearance.fill, tween(300), label = "asr_container")
    val ink by animateColorAsState(appearance.ink, tween(300), label = "asr_content")
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = fill,
        tonalElevation = if (state.status == ASRStatus.Idle) 0.dp else 2.dp,
        modifier = Modifier.height(36.dp).widthIn(min = 36.dp)
            .animateContentSize(animationSpec = MotionScheme.expressive().defaultSpatialSpec()),
    ) {
        AnimatedContent(
            targetState = appearance.face,
            label = "asr_content_switch",
            transitionSpec = {
                (fadeIn(tween(200)) togetherWith fadeOut(tween(200))).using(SizeTransform(clip = false))
            },
        ) { face ->
            if (face == VoiceFace.Meter) {
                RecordingLabel(state.amplitudes, ink)
            } else {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    if (face == VoiceFace.Pulse) {
                        ConnectingDot(ink)
                    } else {
                        Icon(HugeIcons.Voice, stringResource(R.string.asr_button_content_description), tint = ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectingDot(color: Color) {
    val scale = if (com.clma.app.powersave.LocalPowerSaving.current) 1f else {
        rememberInfiniteTransition(label = "asr_pulse").animateFloat(
            initialValue = 0.8f,
            targetValue = 1.2f,
            animationSpec = infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse),
            label = "asr_pulse_scale",
        ).value
    }
    Box(Modifier.size(8.dp).scale(scale).clip(CircleShape).background(color))
}

internal fun meterSamples(samples: List<Float>): List<Float> = when (samples.size) {
    0 -> listOf(0f, 0f, 0f)
    1 -> samples.first().let { listOf(it * 0.5f, it, it * 0.7f) }
    2 -> listOf(samples.first() * 0.6f, samples.last(), samples.last() * 0.8f)
    else -> samples.takeLast(3)
}

@Composable
private fun RecordingLabel(samples: List<Float>, color: Color) {
    Row(
        Modifier.fillMaxHeight().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.height(16.dp),
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            meterSamples(samples).forEachIndexed { index, level ->
                MeterBar(index, level, color)
            }
        }
        Text(
            stringResource(R.string.asr_button_stop),
            style = MaterialTheme.typography.labelLarge,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun MeterBar(index: Int, level: Float, color: Color) {
    val fraction by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "bar_$index",
    )
    val width = 3.5.dp
    Box(
        Modifier.width(width).height(4.dp + (16.dp - 4.dp) * fraction)
            .clip(RoundedCornerShape(width / 2)).background(color)
    )
}
