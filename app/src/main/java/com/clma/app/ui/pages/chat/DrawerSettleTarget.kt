package com.clma.app.ui.pages.chat

import androidx.compose.material3.DrawerValue
import kotlin.math.abs

/** Offset and velocity use the same coordinate system as the anchors, in px and px/s. */
internal fun drawerSettleTarget(
    offset: Float,
    velocity: Float,
    closedAnchor: Float,
    openAnchor: Float,
    velocityThreshold: Float,
): DrawerValue {
    if (velocity != 0f && abs(velocity) >= velocityThreshold) {
        return if ((velocity > 0f) == (openAnchor > closedAnchor)) {
            DrawerValue.Open
        } else {
            DrawerValue.Closed
        }
    }
    return if (abs(offset - openAnchor) < abs(offset - closedAnchor)) {
        DrawerValue.Open
    } else {
        DrawerValue.Closed
    }
}
