package com.clma.app.data.ai.tools

import com.clma.app.data.botmode.BOT_WIDGET_TOOL
import com.clma.app.data.botmode.apps.MOUNT_CHAT_MCP
import com.clma.app.data.botmode.apps.READ_BOT_APP
import com.clma.app.data.botmode.apps.SAVE_BOT_APP
import com.clma.app.data.botmode.BotPeerTools
import com.clma.app.data.botmode.connections.BotConnectionTools
import com.clma.app.data.botmode.connections.BotXResearch
import com.clma.app.data.botmode.inbox.BOT_FOLLOW_UP_TOOL
import com.clma.app.data.botmode.memory.BotMemoryTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ToolDisplayNamesTest {

    @Test
    fun everyHighRiskToolHasADisplayName() {
        val missing = ToolApprovalDefaults.NO_ALWAYS_ALLOW.filter { ToolDisplayNames.resFor(it) == null }
        assertTrue("NO_ALWAYS_ALLOW without display name: $missing", missing.isEmpty())
    }

    @Test
    fun everyRecommendedDangerousToolHasADisplayName() {
        val missing = ToolApprovalDefaults.DANGEROUS_TOOLS.filter { ToolDisplayNames.resFor(it) == null }
        assertTrue("DANGEROUS_TOOLS without display name: $missing", missing.isEmpty())
    }

    /**
     * Every built-in tool declared as `Tool(name = "…")` in the app sources has a display name,
     * so a new tool cannot silently ship with only its raw id. Source scan because LocalTools
     * needs an Android Context; skipped when the sources are not reachable from the test's
     * working directory.
     */
    @Test
    fun everyLiteralToolInTheSourcesHasADisplayName() {
        val root = listOf("src/main/java", "app/src/main/java").map(::File).firstOrNull { it.isDirectory }
        assumeTrue("app sources not found from ${File(".").absolutePath}", root != null)
        val pattern = Regex("""\bTool\(\s*name\s*=\s*"([a-z0-9_]+)"""")
        val found = root!!.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file -> pattern.findAll(file.readText()).map { it.groupValues[1] } }
            .toSet()
        // Connection-test probe tools, never offered to an assistant.
        val notUserFacing = setOf("get_current_time", "readiness_check")
        assertTrue("source scan found too few tools: ${found.size}", found.size > 100)
        val missing = (found - notUserFacing).filter { ToolDisplayNames.resFor(it) == null }.sorted()
        assertTrue("tools without display name: $missing", missing.isEmpty())
    }

    @Test
    fun constantNamedToolsHaveDisplayNames() {
        // Declared via constants rather than literals, so the source scan above misses them.
        val names = listOf(
            "browser_open", "browser_eval_js", "browser_done", "request_secret",
            "generate_image", "edit_image", "generate_video", "data_show",
            "send_voice_note", BOT_WIDGET_TOOL,
            "subagent_create", "subagent_update", "subagent_delete",
            "board_list", "board_get", "board_add", "board_claim",
            "board_update", "board_comment", "board_assign", "bot_working_folder",
            SAVE_BOT_APP, READ_BOT_APP, MOUNT_CHAT_MCP, BOT_FOLLOW_UP_TOOL,
            "list_threads", "open_thread", "post_to_thread", "rename_thread", "thread_notes_update",
            "propose_profile_change",
            "bot_batch", "bot_app_settings",
            BotConnectionTools.MAIL_LIST, BotConnectionTools.MAIL_READ, BotConnectionTools.MAIL_SEND,
            "wait_until", "list_waits", "cancel_wait",
            "propose_bot_skill", "list_bot_skills", "read_bot_skill", "report_bot_skill_step",
        ) + BotMemoryTools.NAMES + BotXResearch.names + BotPeerTools.NAMES
        assertEquals(emptyList<String>(), names.filter { ToolDisplayNames.resFor(it) == null })
    }

    @Test
    fun unknownToolHasNoEntry() {
        assertNull(ToolDisplayNames.resFor("definitely_not_a_tool"))
        assertNull(ToolDisplayNames.resFor("mcp__abcd1234_srv__run"))
    }

    @Test
    fun mcpPartsSplitServerAndTool() {
        assertEquals(
            ToolDisplayNames.McpParts("github", "create_issue"),
            ToolDisplayNames.mcpParts("mcp__abcd1234_github__create_issue"),
        )
        assertEquals(
            ToolDisplayNames.McpParts("my_server", "run__x"),
            ToolDisplayNames.mcpParts("mcp__abcd1234_my_server__run__x"),
        )
        assertNull(ToolDisplayNames.mcpParts("mcp_add"))
        assertNull(ToolDisplayNames.mcpParts("mcp__abcd1234_server"))
        assertNull(ToolDisplayNames.mcpParts("mcp__abcd1234_srv__"))
    }
}
