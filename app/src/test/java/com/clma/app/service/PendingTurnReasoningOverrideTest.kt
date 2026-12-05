package com.clma.app.service

import com.clma.ai.core.ReasoningLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingTurnReasoningOverrideTest {
    @Test
    fun approvalConsumesOnceAfterAllToolsAreApproved() {
        val state = PendingTurnReasoningOverride()
        state.await(ReasoningLevel.HIGH, setOf("first", "second"))
        assertNull(state.onDecision("first", accepted = true, remaining = setOf("second")))
        assertEquals(ReasoningLevel.HIGH, state.onDecision("second", accepted = true, remaining = emptySet()))
        assertNull(state.onDecision("second", accepted = true, remaining = emptySet()))
    }

    @Test
    fun denialClearsTheOverrideEvenWhenOtherToolsStillWait() {
        val state = PendingTurnReasoningOverride()
        state.await(ReasoningLevel.HIGH, setOf("first", "second"))
        assertNull(state.onDecision("first", accepted = false, remaining = setOf("second")))
        assertNull(state.onDecision("second", accepted = true, remaining = emptySet()))
    }

    @Test
    fun unrelatedToolDoesNotConsumeTheSelectedLevel() {
        val state = PendingTurnReasoningOverride()
        state.await(ReasoningLevel.LOW, setOf("same-turn"))
        assertNull(state.onDecision("other", accepted = true, remaining = setOf("same-turn")))
        assertEquals(ReasoningLevel.LOW, state.onDecision("same-turn", accepted = true, remaining = emptySet()))
    }

    @Test
    fun unrelatedLastToolAndNewTurnCannotInheritTheLevel() {
        val state = PendingTurnReasoningOverride()
        state.await(ReasoningLevel.HIGH, setOf("same-turn"))
        assertNull(state.onDecision("same-turn", accepted = true, remaining = setOf("other")))
        assertNull(state.onDecision("other", accepted = true, remaining = emptySet()))
        state.await(ReasoningLevel.HIGH, setOf("stopped"))
        state.clear()
        assertNull(state.onDecision("stopped", accepted = true, remaining = emptySet()))
    }
}
