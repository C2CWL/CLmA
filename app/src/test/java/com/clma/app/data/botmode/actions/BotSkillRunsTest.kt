package com.clma.app.data.botmode.actions

import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.botmode.actions.BotSkillRuns.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BotSkillRunsTest {
    private val skill = BotSkill("revision", "Example", listOf("First step", "Second step"), emptyList())
    private val request = UIMessage.user("Run").copy(
        parts = listOf(BotSkillRuns.request("Run", skill, emptyMap())),
    )

    @Test
    fun restoresOrderedProgressFromChat() {
        val first = report(1, "running")
        val early = report(2, "running")
        val second = report(2, "running")

        assertEquals(listOf(Status.PENDING, Status.PENDING), statuses(emptyList()))
        assertEquals(listOf(Status.RUNNING, Status.PENDING), statuses(listOf(first, early)))
        assertEquals(
            listOf(Status.DONE, Status.DONE),
            statuses(listOf(first, early, report(1, "done"), second, report(2, "done")), loading = false),
        )
    }

    @Test
    fun pendingApprovalKeepsCurrentStepRunningUntilTurnEnds() {
        val approval = UIMessage.assistant("").copy(
            parts = listOf(UIMessagePart.Tool("approval", "test_tool", "{}", approvalState = ToolApprovalState.Pending)),
        )
        val first = report(1, "running")

        assertEquals(listOf(Status.RUNNING, Status.PENDING), statuses(listOf(first, approval), loading = false))
        assertEquals(listOf(Status.FAILED, Status.PENDING), statuses(listOf(first), loading = false))
        assertEquals(
            listOf(Status.FAILED, Status.PENDING),
            statuses(listOf(first, report(1, "failed"), report(2, "running"))),
        )
    }

    @Test
    fun ignoresUnrecordedReportsAndScopesProgressToOneTurn() {
        assertEquals(
            listOf(Status.PENDING, Status.PENDING),
            statuses(listOf(report(1, "running", output = "Invalid step."))),
        )
        val later = UIMessage.user("Another task")
        assertEquals(
            listOf(Status.FAILED, Status.PENDING),
            statuses(listOf(report(1, "running"), later, report(1, "done"))),
        )
        assertTrue(BotSkillRuns.progress(listOf(later, report(1, "running")), loading = true).isEmpty())
    }

    private fun statuses(turn: List<UIMessage>, loading: Boolean = true) =
        BotSkillRuns.progress(listOf(request) + turn, loading).getValue(request.id).statuses

    private fun report(step: Int, status: String, output: String = "Step status recorded.") =
        UIMessage.assistant("").copy(
            parts = listOf(
                UIMessagePart.Tool(
                    toolCallId = "$step-$status",
                    toolName = BotSkillRuns.TOOL,
                    input = """{"step":"$step","status":"$status"}""",
                    output = listOf(UIMessagePart.Text(output)),
                ),
            ),
        )
}
