package com.clma.app.ui.components.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TtsSpeedCycleTest {
    @Test
    fun cyclesThroughSpeeds() {
        assertEquals(1.0f, nextTtsSpeed(0.8f))
        assertEquals(1.2f, nextTtsSpeed(1.0f))
        assertEquals(1.5f, nextTtsSpeed(1.2f))
        assertEquals(0.8f, nextTtsSpeed(1.5f))
    }

    @Test
    fun unknownSpeedReturnsToNormal() {
        assertEquals(1.0f, nextTtsSpeed(2.0f))
    }
}
