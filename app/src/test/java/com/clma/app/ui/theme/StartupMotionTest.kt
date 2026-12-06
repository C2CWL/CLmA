package com.clma.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupMotionTest {
    @Test
    fun unsetAndUnknownValuesKeepTheSystemDefault() {
        assertEquals(StartupMotion.SYSTEM, StartupMotion.fromId(null))
        assertEquals(StartupMotion.SYSTEM, StartupMotion.fromId("future-style"))
        StartupMotion.entries.forEach { assertEquals(it, StartupMotion.fromId(it.id)) }
    }

    @Test
    fun customTransitionsAreShortAndRespectReducedMotion() {
        StartupMotion.entries.forEach { style ->
            assertFalse(style.animate(animationsEnabled = false))
            if (style == StartupMotion.SYSTEM || style == StartupMotion.OFF) {
                assertFalse(style.animate(animationsEnabled = true))
            } else {
                assertTrue(style.animate(animationsEnabled = true))
                assertTrue(style.durationMs in 180L..300L)
            }
        }
    }

    @Test
    fun speedPresetsPreserveDefaultAndOnlyOverrideExitDuration() {
        assertEquals(StartupPace.STANDARD, StartupPace.fromId(null))
        assertEquals(StartupPace.STANDARD, StartupPace.fromId("future"))
        StartupPace.entries.forEach { assertEquals(it, StartupPace.fromId(it.id)) }
        assertTrue(StartupPace.STANDARD.usePlatformExit(StartupMotion.SYSTEM))
        assertFalse(StartupPace.SLOW.usePlatformExit(StartupMotion.SYSTEM))
        assertEquals(0L, StartupPace.STANDARD.durationMs(StartupMotion.SYSTEM, 300, true))
        assertEquals(175L, StartupPace.FAST.durationMs(StartupMotion.ORBIT, 300, true))
        assertEquals(270L, StartupPace.STANDARD.durationMs(StartupMotion.ORBIT, 300, true))
        assertEquals(445L, StartupPace.SLOW.durationMs(StartupMotion.ORBIT, 300, true))
    }

    @Test
    fun customDurationClampsAndOffAndReducedMotionAlwaysWin() {
        assertEquals(450L, StartupPace.CUSTOM.durationMs(StartupMotion.SILK, 450, true))
        assertEquals(100L, StartupPace.CUSTOM.durationMs(StartupMotion.ORBIT, -1, true))
        assertEquals(1200L, StartupPace.CUSTOM.durationMs(StartupMotion.ORBIT, 5000, true))
        assertEquals(0L, StartupPace.CUSTOM.durationMs(StartupMotion.OFF, 450, true))
        assertEquals(0L, StartupPace.OFF.durationMs(StartupMotion.OBSIDIAN, 300, true))
        assertEquals(0L, StartupPace.SLOW.durationMs(StartupMotion.ORBIT, 300, false))
    }

    @Test
    fun customSystemPaceHasVisibleMotionWithoutAlteringTheNativeDefault() {
        assertTrue(StartupPace.STANDARD.usePlatformExit(StartupMotion.SYSTEM))
        assertEquals(StartupMotion.SILK, StartupMotion.SYSTEM.exitVisual())
        assertEquals(StartupMotion.ORBIT, StartupMotion.ORBIT.exitVisual())
        assertEquals(1_200L, StartupPace.CUSTOM.durationMs(StartupMotion.SYSTEM, 1_200, true))
    }

    @Test
    fun thePageIsRevealedEarlyButTheMovingLogoIsStillVisible() {
        val begin = startupExitFrame(0f, separateBackdrop = true)
        val middle = startupExitFrame(.65f, separateBackdrop = true)
        val almostDone = startupExitFrame(.85f, separateBackdrop = true)
        val end = startupExitFrame(1f, separateBackdrop = true)
        assertEquals(1f, begin.backdropAlpha, 0f)
        assertEquals(0f, middle.backdropAlpha, 0f)
        assertTrue(middle.foregroundAlpha > .7f)
        assertTrue(almostDone.foregroundAlpha > 0f)
        assertTrue(almostDone.movement > middle.movement)
        assertEquals(0f, end.foregroundAlpha, 0f)
        val fallback = startupExitFrame(.65f, separateBackdrop = false)
        assertTrue(fallback.foregroundAlpha in 0f..0.5f)
    }
}
