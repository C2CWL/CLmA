package com.clma.app.ui.components.ai

import android.animation.ValueAnimator
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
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
import kotlin.math.roundToInt

internal fun isPowerUltra(levels: List<ReasoningLevel>, level: ReasoningLevel) =
    levels.size >= 3 && level == levels.last() &&
        (level == ReasoningLevel.MAX || level == ReasoningLevel.XHIGH)

@Composable
internal fun powerVioletLabel(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < .5f) Color(0xFFC2B4FF) else Color(0xFF5341AA)

/**
 * Cells, stops and hit testing share the same centers. The pointer follows contiguous cells,
 * while the independent visual spring settles to the selected stop. Settings persist on release.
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
    val dark = colors.surface.luminance() < .5f
    val secondary = colors.onSurfaceVariant
    val accent = if (intense) powerVioletLabel() else if (dark) Color(0xFFC9DAFF) else Color(0xFF305D9A)
    val currentPreview by rememberUpdatedState(onPreview)
    val currentCommit by rememberUpdatedState(onCommit)
    val currentIndex by rememberUpdatedState(safeIndex)
    val visualIndex by animateFloatAsState(safeIndex.toFloat(), spring(dampingRatio = .82f, stiffness = 680f), label = "stepSnap")
    val shader = remember {
        if (Build.VERSION.SDK_INT >= 33) runCatching { createPowerGlassShader() }.getOrNull() else null
    }
    val glint = remember { Animatable(0f) }
    LaunchedEffect(safeIndex) {
        if (ValueAnimator.areAnimatorsEnabled()) {
            glint.snapTo(if (intense) 1f else .55f)
            glint.animateTo(0f, tween(if (intense) 440 else 230))
        }
    }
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
            val diameter = 22.dp.toPx().coerceAtMost(cell)
            val radius = diameter / 2
            val trackHeight = 16.dp.toPx()
            val start = minOf(x(0f), x((count - 1).toFloat())) - radius * .9f
            val end = maxOf(x(0f), x((count - 1).toFloat())) + radius * .9f
            val sizeOfRail = Size(end - start, trackHeight)
            val origin = Offset(start, center.y - trackHeight / 2)
            val thumb = x(visualIndex.coerceIn(0f, (count - 1).toFloat()))
            val specular = if (dark) Color(0xFF333A4D) else Color(0xFFE4EDFC)
            val base = if (dark) Color(0xFF272D3A) else Color(0xFFDCE3EF)
            val fill = if (intense) Color(0xFF8D78DC) else Color(0xFF729DDB)
            drawRoundRect(base, origin, sizeOfRail, CornerRadius(trackHeight / 2))
            if (Build.VERSION.SDK_INT >= 33 && shader != null) {
                configurePowerGlass(shader, start, origin.y, sizeOfRail, thumb, dark, intense, rtl, glint.value)
                drawRoundRect(ShaderBrush(shader), origin, sizeOfRail, CornerRadius(trackHeight / 2))
            } else {
                drawRoundRect(
                    Brush.verticalGradient(listOf(specular, base, base), origin.y, origin.y + trackHeight),
                    origin, sizeOfRail, CornerRadius(trackHeight / 2),
                )
                val from = if (rtl) thumb else start
                val to = if (rtl) end else thumb
                if (to > from) drawRoundRect(fill.copy(alpha = .75f), Offset(from, origin.y), Size(to - from, trackHeight), CornerRadius(trackHeight / 2))
            }
            for (stop in 0 until count) {
                drawCircle(secondary.copy(alpha = .77f), 1.25.dp.toPx(), Offset(x(stop.toFloat()), center.y))
            }
            drawCircle(accent.copy(alpha = glint.value * .17f), radius + 2.2.dp.toPx(), Offset(thumb, center.y))
            drawCircle(Color(0x38060912), radius + .5.dp.toPx(), Offset(thumb, center.y + 1.dp.toPx()))
            drawCircle(Brush.verticalGradient(listOf(Color.White, Color(0xFFDEE8FC)), center.y - radius, center.y + radius), radius, Offset(thumb, center.y))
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

// Local glass shader: no backdrop capture or second render pass inside the separate popup window.
@RequiresApi(33)
private fun createPowerGlassShader() = RuntimeShader("""
    uniform float2 uOrigin;
    uniform float2 uSize;
    uniform float uThumb;
    uniform float uDark;
    uniform float uUltra;
    uniform float uRtl;
    uniform float uGlint;
    half4 main(float2 p) {
        float2 q = (p - uOrigin) / uSize;
        float side = mix(q.x, 1.0 - q.x, uRtl);
        float edge = exp(-q.y * 6.0) * .35 + exp(-abs(1.0 - q.y) * 12.0) * .10;
        float filled = 1.0 - smoothstep(uThumb - .018, uThumb + .018, side);
        float shine = exp(-pow(abs(side - uThumb + .06) * 12.0, 2.0)) * (.08 + uGlint * .24);
        float3 base = mix(float3(.84,.87,.93), float3(.15,.18,.24), uDark);
        float3 frost = mix(float3(.35,.54,.79), float3(.47,.35,.79), uUltra);
        float3 color = mix(base, frost, filled * .78);
        return half4(mix(color, float3(.94,.97,1.0), clamp(edge + shine, 0.0, 1.0)), 1.0);
    }
""".trimIndent())

@RequiresApi(33)
private fun configurePowerGlass(shader: RuntimeShader, left: Float, top: Float, size: Size, thumb: Float, dark: Boolean, ultra: Boolean, rtl: Boolean, glint: Float) {
    fun flag(value: Boolean) = if (value) 1f else 0f
    shader.setFloatUniform("uOrigin", left, top)
    shader.setFloatUniform("uSize", size.width, size.height)
    val fraction = ((thumb - left) / size.width).coerceIn(0f, 1f)
    shader.setFloatUniform("uThumb", if (rtl) 1f - fraction else fraction)
    shader.setFloatUniform("uDark", flag(dark))
    shader.setFloatUniform("uUltra", flag(ultra))
    shader.setFloatUniform("uRtl", flag(rtl))
    shader.setFloatUniform("uGlint", glint)
}
