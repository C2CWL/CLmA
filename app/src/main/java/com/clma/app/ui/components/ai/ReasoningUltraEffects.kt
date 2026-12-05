package com.clma.app.ui.components.ai

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kotlin.math.sin
import kotlin.random.Random

private data class PowerStar(val x: Float, val y: Float, val depth: Int)

/** Atmosphere behind the native slider. No overlay intercepts scrolling, taps or accessibility. */
@Composable
internal fun ReasoningUltraEffects(active: Boolean, content: @Composable () -> Unit) {
    var elapsedMs by remember(active) { mutableLongStateOf(0L) }
    val animate = remember(active) { Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled() }
    val stars = remember {
        val random = Random(0xA930)
        List(44) { PowerStar(random.nextFloat(), random.nextFloat(), it % 3) }
    }
    LaunchedEffect(active, animate) {
        if (!active || !animate) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { elapsedMs = (it - start) / 1_000_000L }
        }
    }

    Box(
        Modifier.fillMaxWidth().drawBehind {
            if (!active) return@drawBehind
            val t = if (animate) elapsedMs else POWER_DRIFT_START_MS
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@drawBehind
            val violet = Color(0xFF8A70DB)
            val pale = Color(0xFFD7C7FF)
            val indigo = Color(0xFF5756BC)
            drawRect(
                Brush.horizontalGradient(listOf(indigo.copy(alpha = .22f), violet.copy(alpha = .13f))),
            )

            // Four broad, dim lobes drift only after the intro. Keep the labels legible.
            repeat(4) { i ->
                val drift = powerAurora(t, i * 1.55f)
                val x = w * (.10f + i * .25f + drift * .06f)
                val y = h * (if (i % 2 == 0) .84f else .10f)
                val tint = if (i % 2 == 0) violet else indigo
                drawRect(
                    Brush.radialGradient(
                        listOf(tint.copy(alpha = .24f + drift * .04f), Color.Transparent),
                        center = Offset(x, y),
                        radius = w * (.26f + i * .025f),
                    ),
                )
            }

            val ink = powerInkOpacity(t)
            if (ink > 0f) {
                drawRect(
                    Brush.radialGradient(
                        listOf(Color(0xFF29234D).copy(alpha = ink), Color.Transparent),
                        center = Offset(w * .86f, h * .58f),
                        radius = w * .72f,
                    ),
                )
            }

            for (star in stars) {
                val drift = powerAurora(t, star.depth * .8f) * (.002f + star.depth * .003f)
                val twinkle = if (!animate) .48f else .48f + .14f * sin(t / 820f + star.x * 17f)
                drawCircle(
                    color = pale.copy(alpha = twinkle * (.28f + star.depth * .17f)),
                    radius = (.42f + star.depth * .22f).dp.toPx(),
                    center = Offset(w * (star.x + drift), h * star.y),
                )
            }

            val sweep = if (animate) powerSweep(t) else null
            if (sweep != null) {
                val x = w * sweep
                val span = w * .22f
                drawRect(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, violet.copy(alpha = .06f), pale.copy(alpha = .28f), Color.Transparent),
                        startX = x - span, endX = x + span,
                    ),
                )
                drawLine(
                    brush = Brush.verticalGradient(listOf(Color.Transparent, pale.copy(alpha = .52f), Color.Transparent)),
                    start = Offset(x - .055f * w, h * .88f),
                    end = Offset(x + .055f * w, h * .12f),
                    strokeWidth = 1.1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        },
    ) {
        content()
    }
}
