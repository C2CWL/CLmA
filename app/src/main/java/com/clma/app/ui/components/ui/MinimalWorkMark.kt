package com.clma.app.ui.components.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.clma.app.data.datastore.LoadingIndicatorStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val TAU = (2.0 * PI).toFloat()

@Composable
internal fun MinimalThinkingRow(
    style: LoadingIndicatorStyle,
    phase: GenerationPhase,
    processingStatus: String?,
    modifier: Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MinimalWorkMark(style, Modifier.size(20.dp))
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
        LoadingIndicatorStyle.PAPER_FOLD -> rememberLoopPhase(2600, 0.12f, "loading-paper-fold")
        else -> null
    }
    val paperFaces = if (style == LoadingIndicatorStyle.PAPER_FOLD) remember { Path() to Path() } else null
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
                LoadingIndicatorStyle.PAPER_FOLD -> paperFaces?.let { (left, right) ->
                    drawPaperFold(t, primary, accent, left, right)
                }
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

private fun DrawScope.drawPaperFold(t: Float, primary: Color, accent: Color, left: Path, right: Path) {
    val fold = sin(TAU * t)
    val turn = cos(TAU * t)
    val leftX = -5.1f - 3.8f * (0.5f + 0.5f * fold)
    val rightX = 5.1f + 3.8f * (0.5f - 0.5f * fold)
    val hinge = 1.1f * turn
    left.apply {
        reset()
        moveTo(hinge, -8.5f)
        lineTo(leftX, 0f)
        lineTo(hinge, 8.5f)
        close()
    }
    right.apply {
        reset()
        moveTo(hinge, -8.5f)
        lineTo(rightX, 0f)
        lineTo(hinge, 8.5f)
        close()
    }
    drawPath(left, primary.copy(alpha = 0.54f + 0.31f * fold))
    drawPath(right, accent.copy(alpha = 0.54f - 0.31f * fold))
    drawLine(
        color = lerp(primary, accent, 0.5f),
        start = Offset(hinge, -8.5f),
        end = Offset(hinge, 8.5f),
        strokeWidth = 0.8f,
        cap = StrokeCap.Round,
    )
}
