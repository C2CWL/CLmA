package com.clma.app.ui.components.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Slider

/** Miuix handles pointer and accessibility progress; this also keeps hardware-key adjustment. */
@Composable
internal fun AppSettingsSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    snap: (Float) -> Float,
    modifier: Modifier = Modifier,
    steps: Int = 0,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
            showKeyPoints = steps > 0,
            modifier = Modifier.fillMaxWidth()
                .semantics { contentDescription = label }
                .onKeyEvent { event ->
                    val direction = when (event.key) {
                        Key.DirectionRight -> if (rtl) -1 else 1
                        Key.DirectionLeft -> if (rtl) 1 else -1
                        Key.DirectionUp -> 1
                        Key.DirectionDown -> -1
                        Key.MoveHome, Key.MoveEnd -> 0
                        else -> return@onKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) {
                        val next = when (event.key) {
                            Key.MoveHome -> snap(valueRange.start)
                            Key.MoveEnd -> snap(valueRange.endInclusive)
                            else -> nextSettingsSliderValue(value, valueRange, steps, direction, snap)
                        }
                        if (next != value) onValueChange(next)
                    } else if (event.type == KeyEventType.KeyUp) {
                        onValueChangeFinished()
                    }
                    true
                }
                .focusable(),
        )
    }
}

internal fun nextSettingsSliderValue(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    direction: Int,
    snap: (Float) -> Float,
): Float {
    val intervals = if (steps > 0) steps + 1 else 100
    val stride = (range.endInclusive - range.start) / intervals
    // With integer-snapped settings a single fractional increment can round to the same value.
    for (offset in 1..intervals) {
        val raw = (value + direction * stride * offset).coerceIn(range)
        val candidate = snap(raw)
        if (candidate != value) return candidate
        if (raw == range.start || raw == range.endInclusive) break
    }
    return value
}
