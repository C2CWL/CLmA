package com.clma.app.ui.components.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionChangelogTest {
    @Test fun `first open shows notes`() {
        assertTrue(shouldShowChangelog("68", null))
    }
    @Test fun `only the dismissed version is suppressed`() {
        assertFalse(shouldShowChangelog("68", "68"))
        assertTrue(shouldShowChangelog("69", "68"))
    }
    @Test fun `parses markdown into presentation blocks`() {
        val raw = """
            ## CLmA 4.9

            - 修复问题
            • Old bullet

            ## Changes
            - Fix issue

            Some note
        """.trimIndent()

        assertEquals(
            listOf(
                ChangelogBlock.Bullet("修复问题"),
                ChangelogBlock.Bullet("Old bullet"),
                ChangelogBlock.Heading("Changes"),
                ChangelogBlock.Bullet("Fix issue"),
                ChangelogBlock.Paragraph("Some note"),
            ),
            parseChangelog(raw, "4.9"),
        )
    }
    @Test fun `keeps an unmatched version heading`() {
        assertEquals(
            listOf(ChangelogBlock.Heading("CLmA 4.9")),
            parseChangelog("## CLmA 4.9", "4.8"),
        )
    }
}
