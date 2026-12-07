package com.clma.app.ui.components.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReasoningSendDragTest {
    @Test
    fun selectsModelStopsFromTopToBottomIncludingOffAboveCancel() {
        assertEquals(0, target(136f, 0f))
        assertEquals(1, target(136f, 44f))
        assertEquals(2, target(136f, 88f))
        assertEquals(3, target(136f, 175.9f))
    }

    @Test
    fun crossAndOutsideAreNotReasoningStops() {
        assertEquals(4, target(136f, 176f))
        assertEquals(4, target(136f, 219.9f))
        assertNull(target(136f, 220f))
        assertNull(target(136f, -1f))
        assertNull(target(156f, 150f))
        assertNull(target(-1f, 150f))
    }

    @Test
    fun unmeasuredOrInvalidMenuCannotSend() {
        assertNull(reasoningSendVerticalTarget(0f, 0f, 156, 0, 4))
        assertNull(reasoningSendVerticalTarget(0f, 0f, 156, 220, 1))
        assertNull(target(Float.NaN, 10f))
        assertNull(target(136f, Float.POSITIVE_INFINITY))
    }

    private fun target(x: Float, y: Float) = reasoningSendVerticalTarget(x, y, 156, 220, 4)
}
