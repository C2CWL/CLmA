package com.clma.app.ui.components

import com.clma.app.ui.components.ai.searchIndicatorActive
import com.clma.app.ui.components.message.*
import com.clma.app.ui.components.message.tools.*
import com.clma.app.ui.components.richtext.*
import com.clma.app.ui.components.ui.*
import org.junit.Assert.*
import org.junit.Test

class ComponentRulesTest {
    @Test fun searchNeedsAServiceUnlessBuiltIn() {
        assertTrue(searchIndicatorActive(true, false, false))
        assertFalse(searchIndicatorActive(false, true, false))
        assertFalse(searchIndicatorActive(false, false, true))
        assertTrue(searchIndicatorActive(false, true, true))
    }

    @Test fun streamingCollapseLeavesPreview() {
        assertEquals(ReasoningCardState.Preview, reasoningToggle(false, true))
        assertEquals(ReasoningCardState.Collapsed, reasoningToggle(false, false))
        assertEquals(ReasoningCardState.Expanded, reasoningToggle(true, true))
    }

    @Test fun narrationUsesFirstNonblankLineAndStrictLimit() {
        assertEquals("first", narrationHeading("\n first \r\nsecond"))
        assertTrue(narrationNeedsDetails("one\ntwo", "one"))
        for (size in 96..97) {
            val body = "x".repeat(size)
            assertEquals(size > 96, narrationNeedsDetails(body, narrationHeading(body)))
        }
    }

    @Test fun shellPreservesInternalWhitespace() {
        assertEquals("a  b", shellCaption(" a\n b "))
        val limit = "x".repeat(40)
        assertEquals(limit, shellCaption(limit))
        assertEquals("$limit…", shellCaption(limit + "x"))
        assertEquals("out \n err", shellExcerpt(" out ", " err "))
        assertEquals("", shellExcerpt(null, "  "))
    }

    @Test fun languageMappingsAreDirectional() {
        assertEquals("kotlin", workspaceLanguage("build.gradle.KTS"))
        assertEquals("groovy", workspaceLanguage("build.gradle"))
        assertEquals("plaintext", workspaceLanguage("kt"))
        assertEquals("plaintext", workspaceLanguage(null))
        assertEquals("cpp", codeFileSuffix("C++"))
        assertEquals("yml", codeFileSuffix("YAML"))
        assertEquals("txt", codeFileSuffix("kt"))
    }

    @Test fun cssIgnoresExtraColonsAndKeepsLastWidth() {
        assertEquals(mapOf("width" to "50%"), htmlProperties("width:1px; bad:a:b; width : 50%"))
        assertEquals(0.5f, htmlProgress("50", ""), 0f)
        assertEquals(0f, htmlProgress("9", "0"), 0f)
        assertEquals(1f, htmlProgress("12", "6"), 0f)
    }

    @Test fun chainShowsTailUnlessExpanded() {
        val steps = listOf(1, 2, 3)
        assertEquals(listOf(2, 3), visibleChainSteps(steps, 2, false))
        assertTrue(visibleChainSteps(steps, 0, false).isEmpty())
        assertSame(steps, visibleChainSteps(steps, Int.MAX_VALUE, false))
        assertSame(steps, visibleChainSteps(steps, 0, true))
    }

    @Test fun avatarUsesUnsignedDigestBytes() {
        assertEquals(248f, avatarHue("Alex"), 0f)
    }
}
