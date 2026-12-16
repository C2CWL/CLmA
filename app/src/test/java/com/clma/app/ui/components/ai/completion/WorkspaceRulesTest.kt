package com.clma.app.ui.components.ai.completion

import androidx.compose.ui.text.TextRange
import org.junit.Assert.*
import org.junit.Test

class WorkspaceRulesTest {
    @Test fun nestedRules() {
        val defaults = WorkspaceIgnoreMatcher()
        val rules = defaults.withGitignore("/src/", "/**/a?.txt\n!keep/a1.txt\n!build/\n/root")
        assertTrue(defaults.isIgnored("src/build", true))
        assertFalse(rules.isIgnored("src/build", true))
        assertTrue(rules.isIgnored("other/build", true))
        assertFalse(rules.isIgnored("other/build", false))
        assertTrue(rules.isIgnored("src\\a1.txt", false))
        assertTrue(rules.isIgnored("src/deep/a2.txt", false))
        assertFalse(rules.isIgnored("src/keep/a1.txt", false))
        assertFalse(rules.isIgnored("src/deep/root", false))
        assertFalse(rules.isIgnored("src/a12.txt", false))
    }

    @Test fun mentionBounds() {
        val reversed = ChatCompletionContext("(@ab)", TextRange(4, 1))
        assertTrue(reversed.hasSelection)
        assertEquals(4, reversed.cursor)
        assertEquals(TextRange(1, 4), workspaceMentionRange(reversed.text, reversed.cursor))
        assertNull(workspaceMentionRange("a@b", 3))
        assertNull(workspaceMentionRange("@a b", 4))
        assertNull(workspaceMentionRange("@", 2))
        assertEquals(TextRange(0, 1), workspaceMentionRange("@", 1))
    }

    @Test fun ranking() {
        assertEquals(1000, workspaceScore("abc", "abc"))
        assertEquals(896, workspaceScore("abcd", "abc"))
        assertEquals(799, workspaceScore("xabc", "abc"))
        assertEquals(494, workspaceScore("xa-b-c", "abc"))
        assertNull(workspaceScore("cba", "abc"))
    }
}
