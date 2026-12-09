package com.clma.app.data.ai

import com.clma.ai.core.MessageRole
import com.clma.ai.provider.TOOL_OUTPUT_PROJECTION_MARKER
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MicroCompactionThresholdTest {
    @Test
    fun configuredThresholdProjectsOlderResultsWithoutChangingCurrentToolPairs() {
        val tools = List(8) { index ->
            UIMessagePart.Tool(
                toolCallId = "call-$index",
                toolName = "example",
                input = "{}",
                output = listOf(UIMessagePart.Text("large result $index ".repeat(300))),
            )
        }
        val user = UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("Check logs")))
        val messages = listOf(user, UIMessage(role = MessageRole.ASSISTANT, parts = tools))
        val compaction = MicroCompaction()
        val spilled = mutableListOf<String>()
        val spill: (String, String) -> String? = { id, text ->
            spilled += text
            "$id.txt"
        }

        assertEquals(0, compaction.project(messages, inputBudget = null, spill = spill).newResults)
        val result = compaction.project(messages, inputBudget = null, thresholdReached = true, spill = spill)
        assertEquals(2, result.newResults)
        assertEquals(2, spilled.size)
        assertEquals(user, result.messages.first())
        val sent = result.messages.last().parts.filterIsInstance<UIMessagePart.Tool>()
        assertEquals(tools.map { it.toolCallId }, sent.map { it.toolCallId })
        assertEquals(tools.drop(2), sent.drop(2))
        assertEquals(tools, messages.last().parts)
        assertTrue(sent.take(2).all { (it.output.single() as UIMessagePart.Text).text.startsWith(TOOL_OUTPUT_PROJECTION_MARKER) })
    }

    @Test
    fun failedSpillNeverRemovesOriginalOutput() {
        val tools = List(7) { index ->
            UIMessagePart.Tool(
                toolCallId = "call-$index",
                toolName = "example",
                input = "{}",
                output = listOf(UIMessagePart.Text("large result ".repeat(300))),
            )
        }
        val messages = listOf(UIMessage(role = MessageRole.ASSISTANT, parts = tools))
        val result = MicroCompaction().project(messages, inputBudget = null, thresholdReached = true) { _, _ -> null }
        assertEquals(0, result.newResults)
        assertEquals(messages, result.messages)
    }

    @Test
    fun giantRecentResultKeepsSanitizedPreviewAndStableReference() {
        val giant = UIMessagePart.Tool(
            toolCallId = "giant",
            toolName = "example",
            input = "{}",
            output = listOf(UIMessagePart.Text("secret giant result ".repeat(3_000))),
        )
        val small = UIMessagePart.Tool("small", "example", "{}", listOf(UIMessagePart.Text("still exact")))
        val messages = listOf(UIMessage(role = MessageRole.ASSISTANT, parts = listOf(giant, small)))
        val compaction = MicroCompaction()
        val pressure = MicroCompaction.RecentOutputPressure(2_000, 1_000)
        val result = compaction.project(
            messages,
            inputBudget = null,
            thresholdReached = true,
            recentOutputPressure = pressure,
            redactPreview = { it.replace("secret", "[redacted]") },
        ) { id, _ -> "$id.txt" }

        assertEquals(1, result.newResults)
        assertEquals(small, result.messages.single().parts.last())
        val notice = ((result.messages.single().parts.first() as UIMessagePart.Tool).output.single() as UIMessagePart.Text).text
        assertTrue(notice.contains("Preview:"))
        assertTrue(notice.contains("[redacted]"))
        assertTrue(!notice.contains("secret"))
        assertTrue(notice.length < 1_000)
        assertEquals(giant, messages.single().parts.first())
        val replay = compaction.project(messages, inputBudget = null) { _, _ -> error("reference should be reused") }
        assertEquals(0, replay.newResults)
        assertEquals(result.messages, replay.messages)
    }
}
