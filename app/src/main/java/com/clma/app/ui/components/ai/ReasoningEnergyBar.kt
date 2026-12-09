package com.clma.app.ui.components.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.clma.ai.core.ReasoningLevel
import com.clma.app.R
import com.clma.app.ui.theme.SettingsDesign
import kotlin.math.roundToInt

/**
 * Use the platform Compose slider for horizontal touch slop, RTL, keyboard and accessibility.
 * Drag updates only this preview; persist one stop when the user finishes the gesture.
 */
@Composable
internal fun ReasoningEnergyBar(
    currentLevel: ReasoningLevel,
    onSelectLevel: (ReasoningLevel) -> Unit,
    onPreviewLevel: (ReasoningLevel) -> Unit,
    levels: List<ReasoningLevel>,
    modifier: Modifier = Modifier,
    labelFor: @Composable (ReasoningLevel) -> String,
) {
    if (levels.size < 2) return
    val currentIndex = levels.indexOf(currentLevel).coerceAtLeast(0)
    var index by remember(levels, currentLevel) { mutableIntStateOf(currentIndex) }
    val haptic = LocalHapticFeedback.current
    val active = MaterialTheme.colorScheme.primary
    val rest = SettingsDesign.secondary()
    val activeTick = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f)
    val rail = MaterialTheme.colorScheme.surfaceContainerHighest
    val selectedLabel = labelFor(levels[index])
    val sliderLabel = stringResource(R.string.reasoning_picker_sheet_title)
    val thumbSize = 24.dp

    fun preview(next: Int) {
        if (next == index) return
        index = next
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onPreviewLevel(levels[next])
    }
    fun commit() {
        if (index != currentIndex) onSelectLevel(levels[index])
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Each label fills one equally sized target. Put the slider's first and last stop
        // over their centers rather than clipping the two end labels.
        val sideInset = ((maxWidth / levels.size - thumbSize) / 2).coerceAtLeast(0.dp)
        Column {
            Slider(
                value = index.toFloat(),
                onValueChange = { preview(it.roundToInt().coerceIn(0, levels.lastIndex)) },
                onValueChangeFinished = ::commit,
                valueRange = 0f..levels.lastIndex.toFloat(),
                steps = (levels.size - 2).coerceAtLeast(0),
                modifier = Modifier.fillMaxWidth().padding(horizontal = sideInset).semantics {
                    contentDescription = sliderLabel
                    stateDescription = selectedLabel
                },
                thumb = {
                    Box(
                        Modifier.size(thumbSize)
                            .background(SettingsDesign.card(), CircleShape)
                            .border(2.dp, active, CircleShape),
                    )
                },
                track = {
                    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                        val y = center.y
                        val rtl = layoutDirection == LayoutDirection.Rtl
                        fun stop(i: Int): Float {
                            val fraction = i.toFloat() / levels.lastIndex
                            return size.width * (if (rtl) 1f - fraction else fraction)
                        }
                        val start = stop(0)
                        val end = stop(levels.lastIndex)
                        val current = stop(index)
                        val stroke = 7.dp.toPx()
                        drawLine(rail, Offset(start, y), Offset(end, y), stroke, StrokeCap.Round)
                        if (index > 0) drawLine(active, Offset(start, y), Offset(current, y), stroke, StrokeCap.Round)
                        for (i in levels.indices) {
                            drawCircle(
                                color = if (i <= index) activeTick else rest.copy(alpha = 0.45f),
                                radius = 1.8.dp.toPx(),
                                center = Offset(stop(i), y),
                            )
                        }
                    }
                },
            )
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                levels.forEachIndexed { i, level ->
                    val selected = index == i
                    Box(
                        modifier = Modifier.weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(SettingsDesign.BadgeShape)
                            .selectable(selected = selected, role = Role.RadioButton, onClick = {
                                preview(i)
                                commit()
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val tint = if (selected) active else rest
                            ReasoningTierMark(level, iconSize = 12.dp, tint = tint)
                            Text(
                                text = labelFor(level),
                                color = tint,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}
