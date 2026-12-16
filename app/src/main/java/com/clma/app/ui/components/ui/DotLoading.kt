package com.clma.app.ui.components.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Single dot that pulses between 30% and 100% opacity; one full pulse takes 2 x [animationDuration]. */
@Preview
@Composable
fun DotLoading(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    animationDuration: Int = 600,
    size: Dp = 16.dp,
) {
    val phase = rememberLoopPhase(
        durationMillis = animationDuration * 2,
        staticPhase = 0.5f,
        label = "dot_loading",
    )
    Box(
        modifier = Modifier
            .size(size)
            .then(modifier)
            .graphicsLayer { alpha = dotLoadingAlpha(phase()) }
            .background(color = color, shape = CircleShape),
    )
}

/** Original tween(600), Reverse pulse: preserve the easing as well as the alpha bounds. */
internal fun dotLoadingAlpha(phase: Float): Float {
    val triangle = 1f - abs(2f * phase - 1f)
    return MIN_ALPHA + (1f - MIN_ALPHA) * FastOutSlowInEasing.transform(triangle)
}

private const val MIN_ALPHA = 0.3f
