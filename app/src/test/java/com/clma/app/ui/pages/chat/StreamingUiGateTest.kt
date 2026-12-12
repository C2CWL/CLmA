package com.clma.app.ui.pages.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamingUiGateTest {
    @Test
    fun `expired window publishes without scanning history`() {
        var checks = 0
        val gate = StreamingUiGate<String>(50L) { _, _ -> checks++; false }
        assertEquals("first", gate.onNext("first", 0L))
        assertEquals("second", gate.onNext("second", 50L))
        assertEquals(0, checks)
    }

    @Test
    fun `structural changes are still published inside the window`() {
        val gate = StreamingUiGate<String>(50L) { _, _ -> false }
        assertEquals("a", gate.onNext("a", 0L))
        assertEquals("b", gate.onNext("b", 10L))
        assertEquals(null, gate.onNext("b", 20L))
    }
}
