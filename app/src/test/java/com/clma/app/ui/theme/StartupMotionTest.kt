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
    fun customTransitionsUseMovingTimeAndRespectReducedMotion() {
        StartupMotion.entries.forEach { style ->
            assertFalse(style.animate(animationsEnabled = false))
            if (style == StartupMotion.SYSTEM || style == StartupMotion.OFF) {
                assertFalse(style.animate(animationsEnabled = true))
            } else {
                assertTrue(style.animate(animationsEnabled = true))
                assertTrue(style.durationMs in 440L..520L)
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
        assertEquals(318L, StartupPace.FAST.durationMs(StartupMotion.ORBIT, 300, true))
        assertEquals(490L, StartupPace.STANDARD.durationMs(StartupMotion.ORBIT, 300, true))
        assertEquals(808L, StartupPace.SLOW.durationMs(StartupMotion.ORBIT, 300, true))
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
    fun markStartsMovingBeforeTheDestinationIsReadyWithoutRevealingIt() {
        val start = startupExitFrame(0, null, separateBackdrop = true, durationMs = 490)
        val pending = startupExitFrame(145, null, separateBackdrop = true, durationMs = 490)
        assertEquals(0f, start.movement, 0f)
        assertTrue(pending.movement > 0.4f)
        assertTrue(pending.traceAlpha > 0f)
        assertEquals(1f, pending.backdropAlpha, 0f)
        assertEquals(1f, pending.foregroundAlpha, 0f)
        assertFalse(pending.finished)
        val justReady = startupExitFrame(145, 145, separateBackdrop = true, durationMs = 490)
        assertEquals(pending.movement, justReady.movement, 0f)
        assertEquals(1f, justReady.backdropAlpha, 0f)
        val afterHandoff = startupExitFrame(250, 145, separateBackdrop = true, durationMs = 490)
        assertTrue(afterHandoff.backdropAlpha < 1f)
        assertEquals(1f, afterHandoff.foregroundAlpha, 0f)
    }

    @Test
    fun longCustomExitRevealsTheReadyDestinationEarlyAndKeepsMoving() {
        fun frame(ms: Long) = startupExitFrame(ms, 80, separateBackdrop = true, durationMs = 3_000)
        assertEquals(0f, frame(300).backdropAlpha, 0f)
        assertEquals(1f, frame(1_000).foregroundAlpha, 0f)
        assertTrue(frame(2_550).traceAlpha > 0.2f)
        assertTrue(frame(2_850).movement > frame(2_550).movement)
        assertFalse(frame(2_999).finished)
        assertTrue(frame(3_000).finished)
        assertEquals(0f, frame(3_000).foregroundAlpha, 0f)
        assertEquals(0f, frame(3_000).traceAlpha, 0f)
    }

    @Test
    fun fastExitStillCoversThePageUntilTheExistingDeadline() {
        val gate = StartupSplashGate(startedAtMs = 0)
        assertTrue(gate.keepOnScreen(599))
        assertFalse(gate.keepOnScreen(600))
        val waiting = startupExitFrame(599, null, separateBackdrop = false, durationMs = 100)
        assertFalse(waiting.finished)
        assertEquals(1f, waiting.foregroundAlpha, 0f)
        val handoff = startupExitFrame(620, 600, separateBackdrop = false, durationMs = 100)
        assertEquals(1f, handoff.backdropAlpha, 0f)
        assertEquals(0.5f, handoff.foregroundAlpha, 0f)
        assertTrue(startupExitFrame(640, 600, separateBackdrop = false, durationMs = 100).finished)
    }
}
