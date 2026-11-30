package com.clma.app.data.ai.transformers

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.db.entity.WorkspaceEntity
import com.clma.workspace.WorkspaceShellStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coverage for [buildWorkspaceReminder] — the pure state -> system-prompt selector.
 *
 * Contract:
 * - bound + READY            -> full `<workspace>` block advertising the workspace_* tools
 * - bound + not READY        -> `<workspace-setup>` telling the model how to guide the user to
 *                               install/repair the rootfs (tailored per DISABLED/INSTALLING/BROKEN)
 * - unbound, workspaces exist -> `<workspace-setup>` telling the model how to guide binding via +
 * - no workspace at all       -> null (nothing injected)
 *
 * Note: the READY block is the only one containing the exact tag `<workspace>`; the guidance
 * blocks use `<workspace-setup>`, so `contains("<workspace>")` distinguishes "tools live" from
 * "tools unavailable, here's how to enable".
 */
class WorkspaceReminderTransformerTest {

    private fun workspace(status: WorkspaceShellStatus, name: String = "demo") = WorkspaceEntity(
        id = "id-$name",
        name = name,
        root = "id-$name",
        shellStatus = status.name,
        createdAt = 0L,
        updatedAt = 0L,
    )

    @Test
    fun `bound and READY yields the full workspace block with tools`() {
        val prompt = buildWorkspaceReminder(workspace(WorkspaceShellStatus.READY, "proj"), hasAnyWorkspace = true)
        requireNotNull(prompt)
        assertTrue(prompt.contains("<workspace>"))
        assertTrue(prompt.contains("proj"))
        assertTrue(prompt.contains("workspace_shell"))
    }

    @Test
    fun `bound but DISABLED yields setup guidance to install the rootfs`() {
        val prompt = buildWorkspaceReminder(workspace(WorkspaceShellStatus.DISABLED), hasAnyWorkspace = true)
        requireNotNull(prompt)
        assertTrue(prompt.contains("<workspace-setup>"))
        // must NOT masquerade as the tools-live block
        assertFalse(prompt.contains("<workspace>"))
        assertTrue(prompt.contains("install its rootfs"))
        assertTrue(prompt.contains(WorkspaceShellStatus.DISABLED.name))
    }

    @Test
    fun `bound but INSTALLING tells the user to wait`() {
        val prompt = buildWorkspaceReminder(workspace(WorkspaceShellStatus.INSTALLING), hasAnyWorkspace = true)
        requireNotNull(prompt)
        assertTrue(prompt.contains("<workspace-setup>"))
        assertTrue(prompt.contains("installing"))
    }

    @Test
    fun `bound but BROKEN tells the user to reinstall or repair`() {
        val prompt = buildWorkspaceReminder(workspace(WorkspaceShellStatus.BROKEN), hasAnyWorkspace = true)
        requireNotNull(prompt)
        assertTrue(prompt.contains("<workspace-setup>"))
        assertTrue(prompt.contains("broken"))
    }

    @Test
    fun `unbound but workspaces exist yields binding guidance`() {
        val prompt = buildWorkspaceReminder(workspace = null, hasAnyWorkspace = true)
        requireNotNull(prompt)
        assertTrue(prompt.contains("<workspace-setup>"))
        assertFalse(prompt.contains("<workspace>"))
        assertTrue(prompt.contains("+ button"))
    }

    @Test
    fun `no workspace at all injects nothing`() {
        val prompt = buildWorkspaceReminder(workspace = null, hasAnyWorkspace = false)
        assertNull(prompt)

    }

    @Test
    fun `os-release should prefer pretty name`() {
        val content = """
            NAME="Alpine Linux"
            ID=alpine
            VERSION_ID=3.24.1
            PRETTY_NAME="Alpine Linux v3.24"
            HOME_URL="https://alpinelinux.org/"
        """.trimIndent()
        assertEquals("Alpine Linux v3.24", parseOsReleaseName(content))
    }

    @Test
    fun `os-release should fall back to name and version`() {
        val content = """
            # comment
            NAME='Ubuntu'
            VERSION_ID="24.04"
        """.trimIndent()
        assertEquals("Ubuntu 24.04", parseOsReleaseName(content))
    }

    @Test
    fun `os-release without name should return null`() {
        assertNull(parseOsReleaseName("ID=unknown\nnot a key value line\n"))
    }

    @Test
    fun `mutable slot write leaves the stable prefix untouched`() {
        val system = UIMessage(
            role = MessageRole.SYSTEM,
            parts = listOf(
                UIMessagePart.Text("stable"),
                UIMessagePart.Text(""),
                UIMessagePart.Text("volatile"),
            ),
        )
        val written = system.writeMutableSystemSlot("workspace reminder")
        val texts = written.parts.filterIsInstance<UIMessagePart.Text>().map { it.text }
        assertEquals(listOf("stable", "workspace reminder", "volatile"), texts)
    }

    @Test
    fun `mutable slot write inserts between a two part system prompt`() {
        val system = UIMessage(
            role = MessageRole.SYSTEM,
            parts = listOf(
                UIMessagePart.Text("stable"),
                UIMessagePart.Text("volatile"),
            ),
        )
        val written = system.writeMutableSystemSlot("workspace reminder")
        val texts = written.parts.filterIsInstance<UIMessagePart.Text>().map { it.text }
        assertEquals(listOf("stable", "workspace reminder", "volatile"), texts)
    }

    @Test
    fun `mutable slot write appends after content already in the slot`() {
        val system = UIMessage(
            role = MessageRole.SYSTEM,
            parts = listOf(
                UIMessagePart.Text("stable"),
                UIMessagePart.Text("before injection"),
                UIMessagePart.Text("volatile"),
            ),
        )
        val written = system.writeMutableSystemSlot("workspace reminder")
        val texts = written.parts.filterIsInstance<UIMessagePart.Text>().map { it.text }
        assertEquals(listOf("stable", "before injection\nworkspace reminder", "volatile"), texts)
    }

    @Test
    fun `os-release name should be sanitized and truncated`() {
        val name = parseOsReleaseName("PRETTY_NAME=\"Distro\u0007 ${"x".repeat(200)}\"")!!
        assertEquals(80, name.length)
        assertEquals("Distro x", name.take(8))
    }
}
