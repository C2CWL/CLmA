package com.clma.app.ui.components.ui

import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Wraps [content] so that a plain tooltip showing [tooltip] appears above it on long press / hover. */
@Composable
fun Tooltip(
    modifier: Modifier = Modifier,
    tooltip: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val state = rememberTooltipState()
    val position = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above)
    TooltipBox(
        modifier = modifier,
        positionProvider = position,
        tooltip = { PlainTooltip { tooltip() } },
        state = state,
    ) {
        content()
    }
}
