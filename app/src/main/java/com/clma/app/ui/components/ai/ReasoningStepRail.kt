package com.clma.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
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
import com.clma.app.R
import com.clma.app.data.datastore.ReasoningRailFx
import com.clma.app.data.datastore.ReasoningRailMotion
import com.clma.app.ui.components.ui.rememberWorkAnimationsEnabled
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.theme.SettingsDesign
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

internal fun isPowerUltra(levels: List<ReasoningLevel>, level: ReasoningLevel) =
    levels.size >= 3 && level == levels.last() &&
        (level == ReasoningLevel.MAX || level == ReasoningLevel.XHIGH)

@Composable
internal fun powerVioletLabel(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < .5f) Color(0xFFC2B4FF) else Color(0xFF5341AA)

/**
 * Thick rounded rail in the DSH style: the lit part glows from the palette's start colour toward a
 * deeper end colour and fills with moving particles as the level rises; a white round thumb follows
 * the finger and snaps to stops. Settings persist on release (or on tapping a label).
 *
 * The particle clock runs only while this rail is composed (the card is open), the page is resumed,
 * system animations are on and the lit level has energy; otherwise one still frame is drawn.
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
    fxOverride: ReasoningRailFx? = null,
    smoothPreviewEffects: Boolean = false,
) {
    val count = levels.size
    if (count < 2) return
    val safeIndex = index.coerceIn(0, count - 1)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    val savedFx = LocalSettings.current.displaySetting.reasoningRailFx
    // Shuffle picks once per opening of the card, not on every recomposition.
    val fx = fxOverride ?: remember(savedFx) { if (savedFx.shuffle) railShuffled().copy(tick = savedFx.tick) else savedFx }
    val railColors = remember(fx.palette, colors.primary, dark) { railColors(fx.palette, colors.primary, dark) }
    val trackBase = if (dark) Color.White.copy(alpha = .10f) else colors.onSurface.copy(alpha = .07f)
    val tickIdle = colors.onSurface.copy(alpha = if (dark) .30f else .22f)
    val cardColor = SettingsDesign.card()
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
        animationSpec = if (dragging) tween(36) else spring(dampingRatio = .9f, stiffness = 900f),
        label = "reasoning-rail-position",
    )
    val activity by animateFloatAsState(
        if (dragging) 1f else 0f,
        animationSpec = tween(if (dragging) 100 else 160),
        label = "reasoning-rail-press",
    )
    val energy by remember(levels) { derivedStateOf { railEnergyAt(levels, visualIndex) } }
    val lit by remember { derivedStateOf { energy > .01f } }

    val animate = rememberWorkAnimationsEnabled() && fx.motion != ReasoningRailMotion.NONE
    var clock by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animate, lit, smoothPreviewEffects) {
        if (!animate || !lit) return@LaunchedEffect
        val base = clock
        val start = withFrameNanos { it }
        var previous = start
        while (true) withFrameNanos { frame ->
            clock = if (smoothPreviewEffects) {
                val elapsedSeconds = (frame - previous) / 1_000_000_000f
                advanceRailEffectPhase(clock, elapsedSeconds, energy)
            } else {
                base + (frame - start) / 1_000_000_000f
            }
            previous = frame
        }
    }
    val burst = remember { Animatable(1f) }
    val topLevel = safeIndex == count - 1 && isPowerUltra(levels, levels[safeIndex])
    LaunchedEffect(topLevel, animate) {
        if (topLevel && animate) {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(650, easing = LinearEasing))
        } else burst.snapTo(1f)
    }
    val scratch = remember { Path() }

    val label = labelFor(safeIndex)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Text(stringResource(R.string.reasoning_rail_faster), color = secondary,
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.reasoning_rail_smarter), color = secondary,
                style = MaterialTheme.typography.labelSmall)
        }
        Canvas(
            Modifier.fillMaxWidth().height(44.dp)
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
                        val inset = railInsetPx(size.height.toFloat())
                        val initial = currentIndex
                        var previewed = initial
                        var committed = false
                        fun move(x: Float) {
                            val position = railPositionAt(x, count, touchWidth, inset, rtl) ?: return
                            dragPosition = position
                            val next = position.roundToInt().coerceIn(0, count - 1)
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
            val inset = railInsetPx(size.height)
            val trackHeight = size.height * .62f
            val frame = RailFrame(
                left = 0f,
                right = size.width,
                centerY = center.y,
                trackHeight = trackHeight,
                thumbX = railStopX(visualIndex, count, size.width, inset, rtl),
                thumbRadius = trackHeight / 2 + 2.dp.toPx(),
                rtl = rtl,
                energy = energy,
                time = clock,
                dragging = activity,
                burst = burst.value,
                stops = count,
                stopX = { railStopX(it.toFloat(), count, size.width, inset, rtl) },
                position = visualIndex,
                particlePhase = if (smoothPreviewEffects) clock else null,
            )
            drawReasoningRail(frame, fx, railColors, trackBase, tickIdle, scratch, cardColor = cardColor, dark = dark)
        }
        // Stop labels sit exactly under their stops; each is also a tap target.
        Layout(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            content = {
                repeat(count) { stop ->
                    val selected = stop == safeIndex
                    val tint = if (selected) accent else secondary
                    Box(
                        Modifier.heightIn(min = 34.dp).widthIn(min = 40.dp)
                            .selectable(selected, enabled = acceptsDrag, role = Role.RadioButton, onClick = {
                                if (!selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                currentPreview(stop)
                                currentCommit(stop)
                            })
                            .padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            labelFor(stop), color = tint,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val inset = railInsetPx(44.dp.toPx())
            val cell = if (count > 1) ((width - inset * 2) / (count - 1)).toInt() else width
            val placeables = measurables.map {
                it.measure(Constraints(maxWidth = maxOf(cell, 40.dp.roundToPx()).coerceAtMost(width)))
            }
            val height = placeables.maxOf { it.height }
            layout(width, height) {
                placeables.forEachIndexed { stop, p ->
                    val cx = railStopX(stop.toFloat(), count, width.toFloat(), inset, false)
                    // Layout handles RTL mirroring of place(); compute in LTR space.
                    val x = (cx - p.width / 2f).roundToInt().coerceIn(0, (width - p.width).coerceAtLeast(0))
                    p.placeRelative(x, (height - p.height) / 2)
                }
            }
        }
    }
}

/** Gap from each track end to the first / last stop: the thumb radius plus a little air. */
private fun androidx.compose.ui.unit.Density.railInsetPx(canvasHeight: Float): Float =
    canvasHeight * .31f + 2.dp.toPx() + 3.dp.toPx()
