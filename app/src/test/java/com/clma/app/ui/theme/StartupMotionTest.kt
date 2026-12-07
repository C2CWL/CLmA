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
                assertTrue(style.durationMs in 300L..400L)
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
        assertEquals(227L, StartupPace.FAST.durationMs(StartupMotion.ORBIT, 300, true))
        assertEquals(350L, StartupPace.STANDARD.durationMs(StartupMotion.ORBIT, 300, true))
        assertEquals(577L, StartupPace.SLOW.durationMs(StartupMotion.ORBIT, 300, true))
    }

    @Test
    fun customDurationClampsAndOffAndReducedMotionAlwaysWin() {
        assertEquals(450L, StartupPace.CUSTOM.durationMs(StartupMotion.SILK, 450, true))
        assertEquals(100L, StartupPace.CUSTOM.durationMs(StartupMotion.ORBIT, -1, true))
        assertEquals(3_000L, StartupPace.CUSTOM.durationMs(StartupMotion.ORBIT, 5000, true))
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
    fun slowExitRevealsThePageEarlyAndKeepsTheMotionVisible() {
        fun frame(progress: Float, separateBackdrop: Boolean = true) =
            startupExitFrame(progress, separateBackdrop, durationMs = 3_000)
        assertEquals(1f, frame(0f).backdropAlpha, 0f)
        assertEquals(0f, frame(.25f).backdropAlpha, 0f)
        assertEquals(1f, frame(.68f).foregroundAlpha, 0f)
        assertTrue(frame(.85f).traceAlpha > .4f)
        assertTrue(frame(.95f).movement > frame(.85f).movement)
        assertEquals(0f, frame(1f).foregroundAlpha, 0f)
        assertEquals(0f, frame(1f).traceAlpha, 0f)
        assertTrue(frame(.65f, separateBackdrop = false).foregroundAlpha in .5f..1f)
    }
}
