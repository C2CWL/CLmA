package com.clma.app.data.botmode.goals

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotGoalProtocolTest {
    @Test
    fun parsesFinalDecisionAndKeepsVisibleReport() {
        val reply = """Summary
<clma-goal>{"status":"completed","detail":"Verified"}</clma-goal>"""
        assertEquals(GoalDecision("completed", "Verified"), goalDecision(reply))
        assertEquals("Summary", visibleGoalText(reply))
    }

    @Test
    fun streamsNoControlMarkup() {
        val tag = "<clma-goal>"
        for (length in 1..tag.length) {
            assertEquals("Summary", visibleGoalText("Summary\n" + tag.take(length)))
        }
        assertEquals("Summary", visibleGoalText("Summary\n${tag}{\"status\":"))
    }

    @Test
    fun rejectsMissingInstructionsAndAmbiguousDecisions() {
        val invalid = """<clma-goal>{"status":"continue","detail":"Progress"}</clma-goal>"""
        val complete = """<clma-goal>{"status":"completed","detail":"Done"}</clma-goal>"""
        assertNull(goalDecision(invalid))
        assertNull(goalDecision("$complete\n$complete"))
        assertNull(goalDecision("$complete\nOther text"))
        assertNull(goalDecision("<clma-goal>{broken}</clma-goal>"))
    }

    @Test
    fun coordinatorGetsFinalDecisionInstructionsAndWorkerGetsPlainTextInstructions() {
        val worker = goalInstruction("Goal", "Step", "Roster", isLead = false, lastTurn = false)
        val coordinator = goalInstruction("Goal", "Step", "Roster", isLead = true, lastTurn = true)
        assertFalse(worker.contains("<clma-goal>"))
        assertTrue(coordinator.contains("final turn"))
        assertFalse(coordinator.contains("\"status\":\"continue\""))
    }
}
