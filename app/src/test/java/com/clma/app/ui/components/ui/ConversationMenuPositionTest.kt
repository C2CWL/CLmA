package com.clma.app.ui.components.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationMenuPositionTest {
    @Test
    fun remainsWithinConversationColumnWithoutCoveringAvatarRail() {
        val anchor = IntRect(65, 350, 300, 394)
        val position = TopActionsPopupPosition(gap = 4, margin = 8, centerOnAnchor = true)
        assertEquals(IntOffset(86, 398), position.calculatePosition(
            anchor, IntSize(390, 820), LayoutDirection.Ltr, IntSize(193, 280),
        ))
    }

    @Test
    fun bottomRowOpensUpAndRtlUsesTheSameAnchorCenter() {
        val position = TopActionsPopupPosition(gap = 4, margin = 8, centerOnAnchor = true)
        assertEquals(IntOffset(86, 446), position.calculatePosition(
            IntRect(65, 730, 300, 774),
            IntSize(390, 820), LayoutDirection.Rtl, IntSize(193, 280),
        ))
    }
}
