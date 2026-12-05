package com.clma.app.ui.components.message

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp

/**
 * Measure the actions and usage chip independently. When the version selector or
 * large text would crowd out the chip, move it to its own end-aligned line.
 */
@Composable
internal fun MessageActionFooter(
    actions: @Composable () -> Unit,
    usage: @Composable () -> Unit,
) {
    Layout(
        content = {
            Box { actions() }
            Box { usage() }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val controls = measurables[0].measure(loose)
        val chip = measurables[1].measure(loose)
        val gap = 4.dp.roundToPx()
        val width = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            constraints.constrainWidth(controls.width + chip.width + gap)
        }
        val placement = messageActionFooterPlacement(
            width, controls.width, controls.height, chip.width, chip.height, gap,
        )
        layout(width, constraints.constrainHeight(placement.height)) {
            controls.placeRelative(0, placement.actionsTop)
            chip.placeRelative(width - chip.width, placement.usageTop)
        }
    }
}
