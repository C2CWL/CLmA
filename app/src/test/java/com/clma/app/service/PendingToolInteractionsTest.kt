package com.clma.app.service

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.tools.ToolApprovalPolicy
import com.clma.app.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingToolInteractionsTest {
    private fun tool(name: String, state: ToolApprovalState = ToolApprovalState.Pending) =
        UIMessagePart.Tool(toolCallId = name, toolName = name, input = "{}", approvalState = state)

    @Test
    fun `retired connector calls neither wait nor hide actual MCP approvals`() {
        val mcp = tool("mcp__github__github_issue_create")
        val messages = listOf(UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(tool("github_issue_create"), tool("connectors_list"), mcp),
        ))
        assertEquals(listOf(mcp), PendingToolInteractions.pendingTools(messages))
    }

    @Test
    fun `only pending tools in the current turn are selected`() {
        val current = tool("ssh_exec_saved")
        val messages = listOf(
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(tool("old"))),
            UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("next"))),
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(
                current,
                tool("approved", ToolApprovalState.Approved),
                tool("answered", ToolApprovalState.Answered("ok")),
                tool("denied", ToolApprovalState.Denied()),
                tool("auto", ToolApprovalState.Auto),
                tool("executed").copy(output = listOf(UIMessagePart.Text("ok"))),
            )),
        )
        assertEquals(listOf(current), PendingToolInteractions.pendingTools(messages))
        assertTrue(PendingToolInteractions.pendingTools(emptyList()).isEmpty())
    }

    @Test
    fun `answering the latest question unblocks continuation and only after its pending sibling`() {
        val old = tool("historical")
        val question = tool(ToolApprovalPolicy.ASK_USER_TOOL_NAME)
        val sibling = tool("other_current_tool")
        val history = listOf(
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(old)),
            UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("current turn"))),
        )
        fun turn(vararg tools: UIMessagePart.Tool) =
            history + UIMessage(role = MessageRole.ASSISTANT, parts = tools.toList())
        val answered = question.copy(approvalState = ToolApprovalState.Answered("test answer"))
        assertTrue(PendingToolInteractions.hasPendingTools(turn(question)))
        assertTrue(PendingToolInteractions.hasPendingTools(turn(answered, sibling)))
        assertEquals(listOf(sibling), PendingToolInteractions.pendingTools(turn(answered, sibling)))
        assertFalse(PendingToolInteractions.hasPendingTools(turn(answered)))
        assertTrue(PendingToolInteractions.pendingTools(turn(answered)).isEmpty())
    }

    @Test
    fun `pending interaction works without a preceding user message`() {
        val pending = tool(ToolApprovalPolicy.ASK_USER_TOOL_NAME)
        assertEquals(listOf(pending), PendingToolInteractions.pendingTools(listOf(
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(pending)),
        )))
    }

    @Test
    fun `node selection reads only the current turn and the selected branch`() {
        val current = tool("ssh_exec_saved")
        val nodes = listOf(
            MessageNode(messages = listOf(UIMessage(
                role = MessageRole.ASSISTANT, parts = listOf(tool("old")),
            ))),
            MessageNode(messages = listOf(UIMessage(
                role = MessageRole.USER, parts = listOf(UIMessagePart.Text("next")),
            ))),
            MessageNode(
                messages = listOf(
                    UIMessage(role = MessageRole.ASSISTANT, parts = listOf(tool("stale_branch"))),
                    UIMessage(role = MessageRole.ASSISTANT, parts = listOf(current)),
                ),
                selectIndex = 1,
            ),
        )
        assertEquals(listOf(current), PendingToolInteractions.pendingFromNodes(nodes))
        assertTrue(PendingToolInteractions.pendingFromNodes(emptyList()).isEmpty())
    }

    @Test
    fun `questions and secrets require input rather than approval`() {
        assertTrue(PendingToolInteractions.needsInput(tool(ToolApprovalPolicy.ASK_USER_TOOL_NAME)))
        assertTrue(PendingToolInteractions.needsInput(tool(ToolApprovalPolicy.REQUEST_SECRET_TOOL_NAME)))
        assertFalse(PendingToolInteractions.needsInput(tool("ssh_exec_saved")))
    }
}
