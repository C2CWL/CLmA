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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
    levels: List<ReasoningLevel>,
    index: Int,
    title: String,
    labelFor: @Composable (Int) -> String,
    onPreview: (Int) -> Unit,
    onCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    acceptsDrag: Boolean = true,
    intense: Boolean = false,
) {
    val count = levels.size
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
    var dragPosition by remember(count, rtl) { mutableStateOf<Float?>(null) }
    val dragging = dragPosition != null
    val visualIndex by animateFloatAsState(
        dragPosition ?: safeIndex.toFloat(),
        animationSpec = tween(if (dragging) 42 else 120, easing = FastOutSlowInEasing),
        label = "reasoning-rail-position",
    )
    val activity by animateFloatAsState(
        if (dragging) 1f else 0f,
        animationSpec = tween(if (dragging) 100 else 150),
        label = "reasoning-starlight",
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
                            val clamped = x.coerceIn(0f, touchWidth)
                            val next = reasoningStepAt(clamped, touchWidth, count, rtl) ?: return
                            dragPosition = reasoningDragPosition(clamped, touchWidth, count, rtl)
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
                            dragPosition = null
                            if (!committed) currentPreview(initial)
                        }
                    }
                } else Modifier),
        ) {
            val cell = size.width / count
            if (cell <= 0f) return@Canvas
            fun x(stop: Float) = cell * (if (rtl) count - stop - .5f else stop + .5f)
            val trackHeight = 4.dp.toPx()
            val left = minOf(x(0f), x((count - 1).toFloat()))
            val right = maxOf(x(0f), x((count - 1).toFloat()))
            val start = x(0f)
            val thumb = x(visualIndex)
            val thumbWidth = minOf((17f + 9f * activity).dp.toPx(), cell * .72f)
            val thumbHeight = (8f + 2f * activity).dp.toPx()
            val rim = androidx.compose.ui.graphics.lerp(accent, Color.White, .36f)

            drawLine(colors.onSurface.copy(alpha = .16f), Offset(left, center.y),
                Offset(right, center.y), trackHeight, cap = StrokeCap.Round)
            if (abs(thumb - start) > 0.5f) {
                drawLine(
                    brush = Brush.linearGradient(
                        listOf(accent.copy(alpha = .48f), accent, rim),
                        start = Offset(start, center.y),
                        end = Offset(thumb, center.y),
                    ),
                    start = Offset(start, center.y),
                    end = Offset(thumb, center.y),
                    strokeWidth = trackHeight,
                    cap = StrokeCap.Round,
                )
            }

            if (activity > .01f) {
                // A short moving flare and a few clipped star glints; no idle animation or stop dots.
                val bloomWidth = (27f + 20f * activity).dp.toPx()
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, accent.copy(alpha = .18f * activity), Color.Transparent),
                        startX = thumb - bloomWidth, endX = thumb + bloomWidth,
                    ),
                    topLeft = Offset(thumb - bloomWidth, center.y - 9.dp.toPx()),
                    size = Size(bloomWidth * 2, 18.dp.toPx()),
                    cornerRadius = CornerRadius(9.dp.toPx()),
                )
                val toward = if (rtl) -1f else 1f
                val wave = visualIndex * 1.9f
                repeat(4) { i ->
                    val sx = thumb + toward * (-32f + 15f * i).dp.toPx()
                    val sy = center.y + (if (i % 2 == 0) -10f else 9f).dp.toPx() +
                        kotlin.math.sin(wave + i) * 3.dp.toPx()
                    if (sx in 4.dp.toPx()..(size.width - 4.dp.toPx())) {
                        val radius = (1.2f + (i % 3) * .48f).dp.toPx() * activity
                        val tint = rim.copy(alpha = (.30f + .14f * i) * activity)
                        drawLine(tint, Offset(sx - radius, sy), Offset(sx + radius, sy), .8.dp.toPx())
                        drawLine(tint, Offset(sx, sy - radius), Offset(sx, sy + radius), .8.dp.toPx())
                    }
                }
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(rim, accent),
                    startY = center.y - thumbHeight / 2,
                    endY = center.y + thumbHeight / 2,
                ),
                topLeft = Offset(thumb - thumbWidth / 2, center.y - thumbHeight / 2),
                size = Size(thumbWidth, thumbHeight),
                cornerRadius = CornerRadius(thumbHeight / 2),
            )
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            repeat(count) { stop ->
                val selected = stop == safeIndex
                Box(
                    Modifier.weight(1f).heightIn(min = 40.dp)
                        .selectable(selected, enabled = acceptsDrag, role = Role.RadioButton, onClick = {
                            if (!selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            currentPreview(stop)
                            currentCommit(stop)
                        }),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val tint = if (selected) accent else secondary
                        ReasoningTierMark(levels[stop], iconSize = 12.dp, tint = tint)
                        Text(
                            labelFor(stop), color = tint,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
