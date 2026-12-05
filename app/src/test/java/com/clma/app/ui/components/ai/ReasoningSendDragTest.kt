package com.clma.app.ui.components.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReasoningSendDragTest {
    @Test
    fun draggingAcrossRowsPicksTheVisibleLevel() {
        assertEquals(0, target(x = 170f, y = 60f))
        assertEquals(1, target(x = 170f, y = 100f))
        assertEquals(2, target(x = 170f, y = 140f))
        assertEquals(3, target(x = 170f, y = 219f))
    }

    @Test
    fun releasingOnOriginalButtonOrOutsideCancels() {
        assertNull(target(x = 170f, y = 251f))
        assertNull(target(x = 240f, y = 100f))
        assertNull(target(x = 39f, y = 100f))
        assertNull(target(x = 170f, y = 59f))
        assertNull(target(x = 170f, y = 220f))
    }

    @Test
    fun noRowsOrNoMeasuredPopupCannotSend() {
        assertNull(reasoningSendTarget(40f, 60f, 40, 60, 200, 0, 4))
        assertNull(reasoningSendTarget(40f, 60f, 40, 60, 200, 160, 0))
    }

    private fun target(x: Float, y: Float): Int? = reasoningSendTarget(x, y, 40, 60, 200, 160, 4)
}
