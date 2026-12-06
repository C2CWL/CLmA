package com.clma.app.ui.components.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReasoningSendDragTest {
    @Test
    fun eachCellSelectsItsVisibleModelStop() {
        assertEquals(0, target(10f, 32f))
        assertEquals(1, target(85f, 60f))
        assertEquals(2, target(120f, 80f))
        assertEquals(3, target(188f, 109f))
    }

    @Test
    fun rightToLeftMatchesTheMirroredStops() {
        assertEquals(3, target(10f, 50f, rtl = true))
        assertEquals(0, target(188f, 50f, rtl = true))
    }

    @Test
    fun onlySendIsSeparateAndReleasingOutsideDoesNotSend() {
        assertEquals(4, target(100f, 110f))
        assertEquals(4, target(100f, 153f))
        assertNull(target(100f, 154f))
        assertNull(target(100f, 30f))
        assertNull(target(5f, 40f))
        assertNull(target(200f, 50f))
    }

    @Test
    fun invalidOrUnmeasuredRailCannotSend() {
        assertNull(reasoningStepAt(0f, 0f, 4, false))
        assertNull(reasoningStepAt(50f, 100f, 1, false))
        assertNull(reasoningStepAt(Float.NaN, 100f, 4, false))
        assertEquals(1, reasoningStepAt(100f, 100f, 2, false))
    }

    private fun target(x: Float, y: Float, rtl: Boolean = false) =
        reasoningSendRailTarget(x, y, 200, 154, 32, 110, 10, 4, rtl)
}
