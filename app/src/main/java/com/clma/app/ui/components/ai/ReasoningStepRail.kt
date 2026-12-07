package com.clma.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.clma.ai.core.ReasoningLevel
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun isPowerUltra(levels: List<ReasoningLevel>, level: ReasoningLevel) =
    levels.size >= 3 && level == levels.last() &&
        (level == ReasoningLevel.MAX || level == ReasoningLevel.XHIGH)

@Composable
internal fun powerVioletLabel(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < .5f) Color(0xFFC2B4FF) else Color(0xFF5341AA)

/**
 * Cells, stops and hit testing share the same centers. The pointer follows contiguous cells,
 * while the thumb eases to the selected stop without bouncing. Settings persist on release.
 */
@Composable
internal fun ReasoningStepRail(
    count: Int,
    index: Int,
    title: String,
    labelFor: @Composable (Int) -> String,
    onPreview: (Int) -> Unit,
    onCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    acceptsDrag: Boolean = true,
    intense: Boolean = false,
) {
    if (count < 2) return
    val safeIndex = index.coerceIn(0, count - 1)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val secondary = colors.onSurfaceVariant
    val accent by animateColorAsState(
        if (intense) powerVioletLabel() else colors.primary,
        animationSpec = tween(140),
        label = "reasoning-rail-accent",
    )
    val currentPreview by rememberUpdatedState(onPreview)
    val currentCommit by rememberUpdatedState(onCommit)
    val currentIndex by rememberUpdatedState(safeIndex)
    val visualIndex by animateFloatAsState(
        safeIndex.toFloat(),
        animationSpec = tween(110, easing = FastOutSlowInEasing),
        label = "reasoning-rail-position",
    )
    val label = labelFor(safeIndex)
    Column(modifier.fillMaxWidth()) {
        Canvas(
            Modifier.fillMaxWidth().height(38.dp)
                .semantics {
                    stateDescription = "$title, $label"
                    progressBarRangeInfo = ProgressBarRangeInfo(safeIndex.toFloat(), 0f..(count - 1).toFloat(), count - 2)
                    setProgress { position ->
                        if (!position.isFinite()) return@setProgress false
                        val next = position.roundToInt().coerceIn(0, count - 1)
                        val changed = next != currentIndex
                        if (changed) { currentPreview(next); currentCommit(next) }
                        changed
                    }
                }
                .then(if (acceptsDrag) Modifier.pointerInput(count, rtl, haptic) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val touchWidth = size.width.toFloat()
                        val initial = currentIndex
                        var previewed = initial
                        var committed = false
                        fun move(x: Float) {
                            val next = reasoningStepAt(x.coerceIn(0f, touchWidth), touchWidth, count, rtl) ?: return
                            if (next != previewed) {
                                previewed = next
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                currentPreview(next)
                            }
                        }
                        down.consume()
                        move(down.position.x)
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val point = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (point.isConsumed || event.changes.count { it.pressed } > 1) break
                                move(point.position.x)
                                point.consume()
                                if (!point.pressed) {
                                    committed = true
                                    currentCommit(previewed)
                                    break
                                }
                            }
                        } finally {
                            if (!committed) currentPreview(initial)
                        }
                    }
                } else Modifier),
        ) {
            val cell = size.width / count
            if (cell <= 0f) return@Canvas
            fun x(stop: Float) = cell * (if (rtl) count - stop - .5f else stop + .5f)
            // Material 3 expressive proportions: keep the thumb separated from both
            // rail segments. The shared cell centers still line up with the labels below.
            val trackHeight = 10.dp.toPx()
            val endInset = minOf(6.dp.toPx(), cell / 2)
            val first = x(0f)
            val last = x((count - 1).toFloat())
            val left = minOf(first, last) - endInset
            val right = maxOf(first, last) + endInset
            val thumb = x(visualIndex)
            val thumbWidth = minOf(6.dp.toPx(), cell * .25f)
            val thumbGap = minOf(4.dp.toPx(), cell * .15f)
            val split = thumbWidth / 2 + thumbGap
            val activeColor = accent.copy(alpha = .24f)
            val inactiveColor = colors.surfaceVariant

            fun rail(from: Float, to: Float, color: Color) {
                val width = to - from
                if (width <= 0f) return
                drawRoundRect(
                    color = color,
                    topLeft = Offset(from, center.y - trackHeight / 2),
                    size = Size(width, trackHeight),
                    cornerRadius = CornerRadius(minOf(width, trackHeight) / 2),
                )
            }
            rail(left, thumb - split, if (rtl) inactiveColor else activeColor)
            rail(thumb + split, right, if (rtl) activeColor else inactiveColor)

            val stopRadius = minOf(1.5.dp.toPx(), cell * .08f)
            for (stop in 0 until count) {
                val stopX = x(stop.toFloat())
                val clearance = abs(thumb - stopX)
                // Fade stops under the moving thumb rather than blinking off at its edge.
                val visibility = ((clearance - split - stopRadius) / thumbGap).coerceIn(0f, 1f)
                val filled = if (rtl) stopX > thumb else stopX < thumb
                drawCircle(
                    color = if (filled) accent else secondary,
                    radius = stopRadius,
                    center = Offset(stopX, center.y),
                    alpha = visibility * (if (filled) .85f else .6f),
                )
            }
            val thumbHeight = 24.dp.toPx()
            drawRoundRect(
                color = accent,
                topLeft = Offset(thumb - thumbWidth / 2, center.y - thumbHeight / 2),
                size = Size(thumbWidth, thumbHeight),
                cornerRadius = CornerRadius(thumbWidth / 2),
            )
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            repeat(count) { stop ->
                val selected = stop == safeIndex
                Box(
                    Modifier.weight(1f).heightIn(min = 40.dp)
                        .selectable(selected, role = Role.RadioButton, onClick = {
                            if (!selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            currentPreview(stop)
                            currentCommit(stop)
                        }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        labelFor(stop), color = if (selected) accent else secondary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
