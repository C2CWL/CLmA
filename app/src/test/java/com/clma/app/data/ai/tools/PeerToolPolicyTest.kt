package com.clma.app.data.ai.tools

import kotlin.uuid.Uuid
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerToolPolicyTest {
    @Test fun `peer policy is deny by default including MCP shell and generic recursion`() {
        listOf("get_time_info", "search_web", "scrape_web", "web_extract").forEach {
            assertTrue(PeerToolPolicy.allows(it))
        }
        listOf("peer_bot_list", "ask_bot", "delegate_bot", "start_thread",
            "coordinate_bots", "peer_task_get", "peer_task_cancel").forEach { assertTrue(PeerToolPolicy.allows(it)) }
        listOf("mcp__GitHub__create_issue", "ssh_exec_saved", "termux_run_command",
            "subagent_dispatch", "mission_dispatch", "tool_open", "workspace_shell", "web_fetch",
            "memory_write", "request_secret", "ask_user", "unknown_future_tool").forEach {
            assertFalse(it, PeerToolPolicy.allows(it))
        }
        val id = Uuid.random()
        PeerToolPolicy.mark(id)
        try { assertTrue(PeerToolPolicy.isPeer(id)) }
        finally { PeerToolPolicy.clear(id) }
        assertFalse(PeerToolPolicy.isPeer(id))
    }
}
