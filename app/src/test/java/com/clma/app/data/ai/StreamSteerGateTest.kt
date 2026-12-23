package com.clma.app.data.ai

import com.clma.ai.ui.StreamChunk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSteerGateTest {
    private var pending = false
    private val gate = StreamSteerGate { pending }

    @Test
    fun pendingBeforeFirstTextWinsEvenWhenCollectorBeatsWatchdog() {
        pending = true
        assertTrue(gate.shouldInterrupt(StreamChunk.TextDelta("t", "first")))
    }

    @Test
    fun watchdogCanInterruptWhileThinkingOrWaitingForText() {
        assertFalse(gate.shouldInterrupt(StreamChunk.ReasoningDelta("r", "thinking")))
        assertFalse(gate.shouldInterrupt(StreamChunk.TextStart("t")))
        assertFalse(gate.shouldInterrupt(StreamChunk.TextDelta("t", "\n")))
        pending = true
        assertTrue(gate.shouldInterrupt())
        assertTrue(gate.shouldInterrupt(StreamChunk.TextDelta("t", "late")))
    }

    @Test
    fun bothPathsDeferUntilStepBoundaryEvenAcrossTextParts() {
        assertFalse(gate.shouldInterrupt(StreamChunk.TextDelta("a", "下面的 Teto")))
        pending = true
        assertFalse(gate.shouldInterrupt())
        assertFalse(gate.shouldInterrupt(StreamChunk.TextDelta("a", " 不需要勾选。")))
        assertFalse(gate.shouldInterrupt(StreamChunk.TextEnd("a")))
        assertFalse(gate.shouldInterrupt())
        assertFalse(gate.shouldInterrupt(StreamChunk.TextDelta("b", "下一段")))
        assertTrue(StreamSteerGate { pending }.shouldInterrupt())
    }
}
