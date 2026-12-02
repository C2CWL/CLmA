package com.clma.app.ui.components.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetListOverscrollTest {
    @Test
    fun `downward leftover at list top is consumed`() {
        assertTrue(shouldConsumeSheetTopOverscroll(18f, canScrollBackward = false))
    }

    @Test
    fun `downward scroll away from top stays with the list`() {
        assertFalse(shouldConsumeSheetTopOverscroll(18f, canScrollBackward = true))
    }

    @Test
    fun `upward drag at top is never blocked`() {
        assertFalse(shouldConsumeSheetTopOverscroll(-18f, canScrollBackward = false))
    }
}
