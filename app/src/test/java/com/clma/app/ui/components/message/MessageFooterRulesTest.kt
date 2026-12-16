package com.clma.app.ui.components.message

import com.clma.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageFooterRulesTest {
    @Test
    fun speechFiltersPreserveThePreviousTextWhenAFilterFindsNothing() {
        assertEquals("hello", messageSpeechText("intro “hello (aside)”", true, true))
        assertEquals("(aside)", messageSpeechText("intro “(aside)”", true, true))
        assertEquals("hello", messageSpeechText("hello (aside)", true, true))
        assertEquals("intro “hello”", messageSpeechText("intro “hello”", false, false))
    }

    @Test
    fun providerTakesPriorityAndEstimatesKeepTheirPrefix() {
        assertEquals("$0.25", turnUsageCostLabel(0.25, 1L))
        assertEquals("~$0.000001", turnUsageCostLabel(0.0, 1L))
        assertNull(turnUsageCostLabel(Double.NaN, -1L))
    }

    @Test
    fun minutesUseWholeSeconds() {
        assertEquals("1m 00s", turnDurationLabel(60_999L))
        assertEquals("61m 01s", turnDurationLabel(3_661_000L))
    }

    @Test
    fun anonymousShellMatchesByIdentityEvenBeforeBlankText() {
        fun shell() = UIMessagePart.Tool(toolCallId = "", toolName = "workspace_shell", input = "{}")
        val first = shell()
        val last = shell()
        val parts = listOf(first, UIMessagePart.Text(" "), last)
        assertTrue(shellInlineOutputShouldCollapse(parts, first))
        assertFalse(shellInlineOutputShouldCollapse(parts, last))
    }
}
