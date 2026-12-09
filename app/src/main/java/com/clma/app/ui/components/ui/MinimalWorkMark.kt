package com.clma.app.ui.components.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.clma.app.data.datastore.LoadingIndicatorStyle
import kotlin.math.PI
import kotlin.math.sin

private const val TAU = (2.0 * PI).toFloat()

@Composable
internal fun MinimalThinkingRow(
    style: LoadingIndicatorStyle,
    phase: GenerationPhase,
    processingStatus: String?,
    modifier: Modifier,
    indicatorSize: Dp,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MinimalWorkMark(style, Modifier.size(indicatorSize))
        ThinkingLabel(
            processingStatus = processingStatus,
            phase = phase,
            ellipsis = true,
            shimmerPhase = null,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
internal fun MinimalWorkMark(style: LoadingIndicatorStyle, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val accent = lerp(primary, MaterialTheme.colorScheme.tertiary, 0.7f)
    val phase = when (style) {
        LoadingIndicatorStyle.INK_FLOW -> rememberLoopPhase(1850, 0.18f, "loading-ink-flow")
        LoadingIndicatorStyle.ARC_MEET -> rememberLoopPhase(1900, 0.24f, "loading-arc-meet")
        LoadingIndicatorStyle.GLINT_SWEEP -> rememberLoopPhase(1650, 0.45f, "loading-glint-sweep")
        else -> null
    }
    Canvas(modifier = modifier) {
        if (size.minDimension <= 0f) return@Canvas
        val unit = size.minDimension / 24f
        // Keep the same geometry in the compact chat row and the app's larger loader slots.
        withTransform({
            translate(center.x, center.y)
            scale(unit, unit, pivot = Offset.Zero)
        }) {
            val t = phase?.invoke() ?: 0f
            when (style) {
                LoadingIndicatorStyle.INK_FLOW -> drawInkFlow(t, primary, accent)
                LoadingIndicatorStyle.ARC_MEET -> drawArcMeet(t, primary, accent)
                LoadingIndicatorStyle.GLINT_SWEEP -> drawGlintSweep(t, primary, accent)
                else -> {
                    drawCircle(primary.copy(alpha = 0.35f), radius = 6.3f, center = Offset.Zero, style = Stroke(1.4f))
                    drawCircle(primary, radius = 2.4f, center = Offset.Zero)
                }
            }
        }
    }
}

private fun DrawScope.drawInkFlow(t: Float, primary: Color, accent: Color) {
    for (row in 0..2) {
        val wave = 0.5f + 0.5f * sin(TAU * (t - 0.21f * row))
        val y = (row - 1) * 4.8f
        val length = 5.8f + 8.8f * wave
        val drift = (wave - 0.5f) * 4.4f
        drawLine(
            color = lerp(primary, accent, row * 0.42f).copy(alpha = 0.38f + 0.62f * wave),
            start = Offset(drift - length / 2f, y),
            end = Offset(drift + length / 2f, y),
            strokeWidth = 1.85f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawArcMeet(t: Float, primary: Color, accent: Color) {
    val motion = sin(TAU * t)
    val convergence = (1f + motion) * 0.5f
    // Rings never touch: two clean strokes approach with enough air to hold at 20dp.
    val outerRadius = 8.6f - 1.4f * convergence
    val innerRadius = 4.2f + 0.8f * convergence
    val arcSweep = 101f + 33f * convergence
    drawArc(
        color = primary,
        startAngle = -134f + 26f * motion,
        sweepAngle = arcSweep,
        useCenter = false,
        topLeft = Offset(-outerRadius, -outerRadius),
        size = Size(2 * outerRadius, 2 * outerRadius),
        style = Stroke(width = 1.75f, cap = StrokeCap.Round),
    )
    drawArc(
        color = accent.copy(alpha = 0.72f + 0.20f * convergence),
        startAngle = 52f - 26f * motion,
        sweepAngle = arcSweep - 12f,
        useCenter = false,
        topLeft = Offset(-innerRadius, -innerRadius),
        size = Size(2 * innerRadius, 2 * innerRadius),
        style = Stroke(width = 1.4f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawGlintSweep(t: Float, primary: Color, accent: Color) {
    // Fading in/out at the ends makes the restart invisible, without a shimmer layer.
    val lit = sin(PI.toFloat() * t).coerceIn(0f, 1f)
    val travel = t * 15f - 7.5f
    val head = minOf(8.6f, travel + 2.0f)
    val tail = maxOf(-8.6f, travel - 4.4f)
    for (row in 0..1) {
        val y = if (row == 0) -2.8f else 2.8f
        val tone = if (row == 0) primary else accent
        drawLine(
            tone.copy(alpha = if (row == 0) 0.25f else 0.16f),
            Offset(-8.6f, y), Offset(8.6f, y), strokeWidth = 1.65f, cap = StrokeCap.Round,
        )
        val start = if (row == 0) tail else maxOf(-8.6f, tail - 1.2f)
        val end = if (row == 0) head else maxOf(-8.6f, head - 2.5f)
        if (end > start && lit > 0f) {
            drawLine(
                tone.copy(alpha = lit * (if (row == 0) 0.94f else 0.72f)),
                Offset(start, y), Offset(end, y), strokeWidth = 1.85f, cap = StrokeCap.Round,
            )
        }
    }
}
