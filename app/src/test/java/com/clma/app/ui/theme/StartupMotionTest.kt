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
}
