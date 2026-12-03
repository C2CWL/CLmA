package com.clma.app.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompactionQualityTest {
    @Test
    fun `automatic attempts stop on the second consecutive failure`() {
        assertTrue(CompactionQuality.canRetry(0))
        assertTrue(CompactionQuality.canRetry(1))
        assertFalse(CompactionQuality.canRetry(2))
        assertFalse(CompactionQuality.canRetry(3))
    }

    @Test
    fun `a stored summary needs two newer messages before another automatic rewrite`() {
        assertFalse(CompactionQuality.hasEnoughGrowth(0))
        assertFalse(CompactionQuality.hasEnoughGrowth(1))
        assertTrue(CompactionQuality.hasEnoughGrowth(2))
    }

    @Test
    fun `blank unchanged and repetitive candidates are rejected before storage`() {
        assertNotNull(CompactionQuality.rejection(" \n", null, 100, 0))
        assertNotNull(CompactionQuality.rejection(" same   summary ", "Same summary", 100, 10))
        assertNotNull(CompactionQuality.rejection("Goal\nTried\nGoal\nTried\nGoal\nTried", null, 100, 20))
        assertNotNull(CompactionQuality.rejection("*".repeat(150), null, 100, 50))
        assertNull(CompactionQuality.rejection("Goal\nTried\nVerified", "Old", 100, 20))
    }

    @Test
    fun `a candidate must save at least fifteen percent of the active input`() {
        assertNull(CompactionQuality.rejection("New summary", null, 100, 85))
        assertEquals(
            "Compaction must reduce the active input by at least 15%",
            CompactionQuality.rejection("New summary", null, 100, 86),
        )
    }
}
