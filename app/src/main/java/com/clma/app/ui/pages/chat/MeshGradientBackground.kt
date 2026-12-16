package com.clma.app.ui.pages.chat

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.isActive
import com.clma.app.powersave.LocalPowerSaving
import com.clma.app.ui.theme.LocalDarkMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun sky(dark: Boolean): Brush = Brush.verticalGradient(
    0f to if (dark) Color(0xFF1B2A45) else Color(0xFFAFD0F2),
    0.22f to if (dark) Color(0xFF15223A) else Color(0xFFCBE0F6),
    0.45f to if (dark) Color(0xFF0D1626) else Color(0xFFF1F7FD),
    0.65f to if (dark) Color(0xFF0A0F18) else Color(0xFFFFFFFF),
    1f to if (dark) Color(0xFF080B12) else Color(0xFFFFFFFF),
)

private class Light(
    val day: Color,
    val night: Color,
    val period: Int,
    val loops: Int,
    val origin: Offset,
    val travel: Offset,
    val shift: Float,
    val verticalRate: Float,
    val scale: Float,
)

private val lights = listOf(
    Light(
        Color(0xFF9EC5F0).copy(alpha = 0.72f), Color(0xFF3E6FB0).copy(alpha = 0.56f),
        5_500, 20, Offset(0.48f, 0.08f), Offset(0.38f, 0.18f),
        0f, 1.15f, 0.36f,
    ),
    Light(
        Color(0xFFA8E6E0).copy(alpha = 0.56f), Color(0xFF2E7D74).copy(alpha = 0.44f),
        7_000, 1, Offset(0.18f, 0.24f), Offset(0.30f, 0.20f),
        PI.toFloat() * 0.55f, 1f, 0.28f,
    ),
    Light(
        Color(0xFFB6D7F2).copy(alpha = 0.62f), Color(0xFF4A6E96).copy(alpha = 0.48f),
        8_500, 10, Offset(0.82f, 0.12f), Offset(-0.34f, 0.18f),
        PI.toFloat() * 0.9f, 0.9f, 0.30f,
    ),
    Light(
        Color(0xFFFFC8D2).copy(alpha = 0.42f), Color(0xFF7C5F9E).copy(alpha = 0.32f),
        6_200, 10, Offset(0.58f, 0.34f), Offset(0.28f, 0.16f),
        PI.toFloat() * 1.25f, 1.1f, 0.26f,
    ),
)

internal fun phaseAtElapsed(elapsedMillis: Float, durationMillis: Int, loops: Int): Float {
    val duration = durationMillis.toFloat()
    val turns = elapsedMillis.mod(duration * loops) / duration
    return turns * (2f * PI.toFloat())
}

private fun DrawScope.paintLights(time: Float, dark: Boolean) {
    val width = size.width
    val height = size.height
    val span = maxOf(width, height)
    for (light in lights) {
        val angle = phaseAtElapsed(time, light.period, light.loops)
        val x = width * light.origin.x + sin(angle + light.shift) * width * light.travel.x
        val y = height * light.origin.y + cos(angle * light.verticalRate) * height * light.travel.y
        val position = Offset(x, y)
        val radius = span * light.scale
        val tint = if (dark) light.night else light.day
        val brush = Brush.radialGradient(listOf(tint, Color.Transparent), position, radius)
        drawCircle(brush, radius, position)
    }
}

@Composable
private fun rememberMeshTime(): MutableFloatState {
    val time = remember { mutableFloatStateOf(0f) }
    val owner = LocalLifecycleOwner.current
    val frozen = LocalPowerSaving.current
    LaunchedEffect(owner, frozen) {
        if (!frozen) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Exclude time spent in the background or in power saving mode.
                val firstFrame = withInfiniteAnimationFrameMillis { it }
                val epoch = firstFrame - time.floatValue.toLong()
                while (isActive) {
                    time.floatValue = (withInfiniteAnimationFrameMillis { it } - epoch).toFloat()
                }
            }
        }
    }
    return time
}

@Composable
fun MeshGradientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val clock = rememberMeshTime()
    val dark = LocalDarkMode.current
    Box(modifier.fillMaxSize().background(sky(dark))) {
        Canvas(Modifier.fillMaxSize()) { paintLights(clock.floatValue, dark) }
        content()
    }
}
