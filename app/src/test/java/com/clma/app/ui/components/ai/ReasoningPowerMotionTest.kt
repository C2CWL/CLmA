package com.clma.app.ui.components.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningPowerMotionTest {
    @Test fun sweepStartsOffscreenRightAndFinishesOffscreenLeft() {
        assertTrue(powerSweep(0L)!! > 1f)
        assertTrue(powerSweep(650L)!! > powerSweep(1_150L)!!)
        assertTrue(powerSweep(POWER_INTRO_DURATION_MS)!! < 0f)
        assertNull(powerSweep(POWER_INTRO_DURATION_MS + 1))
    }

    @Test fun inkIsOneBriefEnvelope() {
        assertEquals(0f, powerInkOpacity(69L), .001f)
        assertTrue(powerInkOpacity(120L) < powerInkOpacity(170L))
        assertTrue(powerInkOpacity(380L) < powerInkOpacity(170L))
        assertEquals(0f, powerInkOpacity(500L), .001f)
    }

    @Test fun auroraStartsAfterSweepAndRampsIn() {
        assertEquals(0f, powerAurora(2_399L, 1f), .001f)
        assertEquals(0f, powerAurora(2_400L, 1f), .001f)
        assertTrue(powerAurora(2_410L, 1f) < powerAurora(3_000L, 1f))
    }

    @Test fun popupStaysOnscreenEvenWhenTheWindowIsTight() {
        assertEquals(10, fitPowerPopupAxis(-40, 400, 320, 10))
        assertEquals(70, fitPowerPopupAxis(300, 400, 320, 10))
        assertEquals(3, fitPowerPopupAxis(-20, 326, 320, 10))
        assertEquals(0, fitPowerPopupAxis(90, 100, 120, 10))
    }
}
