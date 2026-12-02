package com.clma.app.ui.components.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomSheetListGesturesTest {
    @Test
    fun `downward overscroll at list top is consumed`() {
        assertTrue(shouldConsumeTopOverscroll(-18f, canScrollBackward = false))
    }

    @Test
    fun `downward scroll away from top stays with the list`() {
        assertFalse(shouldConsumeTopOverscroll(-18f, canScrollBackward = true))
    }

    @Test
    fun `upward fling at top is not consumed`() {
        assertFalse(shouldConsumeTopOverscroll(18f, canScrollBackward = false))
    }

    @Test
    fun `no list state does not consume sheet gestures`() {
        assertFalse(shouldConsumeTopOverscroll(-18f, canScrollBackward = null))
    }
}
