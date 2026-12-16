package com.clma.app.ui.hooks

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import kotlin.math.roundToInt

private const val AVATAR_SPIN_MILLIS = 3000

/**
 * Shape of an avatar: a plain circle, except while [loading] is true and power saving is off,
 * when it becomes a cookie shape that turns once every 3 seconds.
 */
@Composable
fun rememberAvatarShape(loading: Boolean): Shape {
    val powerSaving = com.clma.app.powersave.LocalPowerSaving.current
    if (!loading || powerSaving) return CircleShape

    val spin = rememberInfiniteTransition()
    val degrees = spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = AVATAR_SPIN_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
    )
    return MaterialShapes.Cookie6Sided.toShape(degrees.value.roundToInt())
}
