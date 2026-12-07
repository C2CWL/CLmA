package com.clma.app.connectors

import com.clma.ai.core.Tool
import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessagePart
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetiredGitHubConnectorTest {
    @Test
    fun `stale built-in cannot execute even if marked approved`() = runBlocking {
        val tool = Tool("github_issue_create", "Retired", execute = { error("must not execute") })
        assertFalse(ConnectorWriteApproval.requiresApproval(tool.name))
        val out = ConnectorWriteApproval.execute(tool, JsonObject(emptyMap()), "chat", "call", true, false)
        assertTrue((out.single() as UIMessagePart.Text).text.contains("connector_removed"))
    }

    @Test
    fun `old pending history is completed as unavailable without approving it`() {
        val old = UIMessagePart.Tool("id", "github_repository", "{}", approvalState = ToolApprovalState.Pending)
        val retired = RetiredGitHubConnector.unavailable(old)
        assertFalse(retired.isPending)
        assertTrue(retired.isExecuted)
        assertEquals(old.toolCallId, retired.toolCallId)
    }

    @Test
    fun `a user-configured MCP tool is not a retired built-in`() {
        assertFalse(RetiredGitHubConnector.isTool("mcp__github__github_repository"))
        assertFalse(RetiredGitHubConnector.isTool("mcp__abcdef01_github__create_issue"))
    }
}
