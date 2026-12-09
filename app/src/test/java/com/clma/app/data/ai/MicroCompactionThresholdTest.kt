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
    fun severalRecentMediumResultsAreReducedOnlyUntilRequestFits() {
        val tools = List(5) { index ->
            UIMessagePart.Tool("call-$index", "example", "{}", listOf(UIMessagePart.Text("x".repeat(30_000))))
        }
        val messages = listOf(UIMessage.user("Inspect these results"), UIMessage(role = MessageRole.ASSISTANT, parts = tools))
        val before = RequestTokenBudget.projectedTokens(messages, emptyList())
        val trigger = before - 14_999
        val pressure = MicroCompaction.requestPressure(before, 0, trigger, inputCapacity = 64_000, maxBytes = 1_000_000)
        val saved = mutableMapOf<String, String>()
        val projection = MicroCompaction().project(
            messages, inputBudget = null, isReadable = saved::containsKey,
            recentOutputPressure = requireNotNull(pressure),
            redactPreview = { it },
        ) { id, full -> "$id.txt".also { saved[it] = full } }

        assertEquals(2, projection.newResults)
        assertTrue(RequestTokenBudget.projectedTokens(projection.messages, emptyList()) < trigger)
        assertEquals(tools, messages.last().parts)
        assertEquals(tools.map { it.toolCallId }, projection.messages.last().getTools().map { it.toolCallId })
        assertEquals(tools.drop(2), projection.messages.last().parts.drop(2))
    }

    @Test
    fun bytePressureCanProjectReadBackPagesButNotErrorEnvelopes() {
        val page = UIMessagePart.Tool("read-1", "tool_output_read", "{}", listOf(UIMessagePart.Text("文".repeat(12_000))))
        val failure = page.copy(toolCallId = "read-2", output = listOf(UIMessagePart.Text("{\"error\":\"" + "a".repeat(6_000) + "\"}")))
        val messages = listOf(UIMessage(role = MessageRole.ASSISTANT, parts = listOf(page, failure)))
        val result = MicroCompaction().project(
            messages, inputBudget = null,
            recentOutputPressure = MicroCompaction.RecentOutputPressure(reductionTokens = 0, reductionBytes = 20_000),
            redactPreview = { it },
        ) { id, _ -> "$id.txt" }

        assertEquals(1, result.newResults)
        assertEquals(failure, result.messages.single().parts.last())
        assertTrue(PreSendContextGuard.rawRequestBytes(messages, { null }) -
            PreSendContextGuard.rawRequestBytes(result.messages, { null }) >= 20_000)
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
        val pressure = MicroCompaction.RecentOutputPressure(reductionTokens = 2_000)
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
