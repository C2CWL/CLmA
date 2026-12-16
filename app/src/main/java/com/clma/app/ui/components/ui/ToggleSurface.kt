package com.clma.app.ui.components.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp

/**
 * Clickable surface that reports a checked/unchecked state to accessibility services.
 * Checked: primary content color over [checkedColor] (transparent unless the caller sets one).
 * Unchecked: onSurface content color over a transparent background. Pill shaped by default,
 * labelLarge text style, no elevation.
 */
@Composable
fun ToggleSurface(
    checked: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    onClick: () -> Unit = {},
    // Background while checked; transparent by default so existing callers look the same.
    checkedColor: Color = Color.Transparent,
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val background = if (checked) checkedColor else Color.Transparent
    val foreground = if (checked) scheme.primary else scheme.onSurface
    val stateModifier = modifier.semantics {
        toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
    }
    Surface(
        onClick = onClick,
        modifier = stateModifier,
        enabled = true,
        shape = shape,
        color = background,
        contentColor = foreground,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        ProvideTextStyle(value = MaterialTheme.typography.labelLarge, content = content)
    }
}
