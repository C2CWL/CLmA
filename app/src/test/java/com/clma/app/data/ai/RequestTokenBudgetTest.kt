package com.clma.app.data.ai

import com.clma.ai.core.InputSchema
import com.clma.ai.core.TokenUsage
import com.clma.ai.core.Tool
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.tools.truncateToolResult
import com.clma.app.data.botmode.BotCostPolicy
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestTokenBudgetTest {
    @Test
    fun `reply tokens are reserved before triggering compaction`() {
        assertEquals(8_000, ContextBudgetPlanner.inputCapacity(contextLength = 10_000, reservedTokens = 2_000))
        assertEquals(1, ContextBudgetPlanner.inputCapacity(contextLength = 10_000, reservedTokens = 11_000))
    }

    @Test
    fun `one or two messages with a huge spilled result stay below the trigger`() {
        val raw = "build output line\n".repeat(100_000)
        val capped = truncateToolResult(raw, maxTokens = 1_000)
        assertTrue(capped.truncated)
        val call = UIMessagePart.Tool(toolCallId = "call", toolName = "build", input = "{}")
        val original = UIMessage.assistant("").copy(parts = listOf(call.copy(output = listOf(UIMessagePart.Text(raw)))))
        val projected = original.copy(parts = listOf(call.copy(output = listOf(UIMessagePart.Text(capped.text)))))
        val budget = RequestTokenBudget()
        val user = UIMessage.user("Run the build")
        budget.startAttempt(200).apply {
            observe(TokenUsage(promptTokens = 350, completionTokens = 60))
            complete()
        }
        val trigger = ContextBudgetPlanner.inputCapacity(contextLength = 10_000, reservedTokens = 2_000)
        assertTrue(RequestTokenBudget.projectedTokens(listOf(user, original), emptyList()) >= trigger)
        for (history in listOf(listOf(projected), listOf(user, projected))) {
            val tokens = RequestTokenBudget.projectedTokens(history, emptyList())
            assertFalse(budget.estimate(tokens).inputTokens >= trigger)
        }
    }

    @Test
    fun `idle threshold includes projected system prompt and tool schema`() {
        val provider = ProviderSetting.OpenAI(includeHistoryReasoning = false)
        val history = listOf(UIMessage.user("A question"), UIMessage.assistant("An answer"))
        val system = UIMessage.system("Instructions ".repeat(300))
        val tool = Tool(
            name = "lookup",
            description = "Look up a record",
            parameters = { InputSchema.Obj(buildJsonObject { put("record", "identifier ".repeat(250)) }) },
            execute = { error("Budget checks never execute tools") },
        )
        val budget = RequestTokenBudget()
        val withoutDefinitions = RequestTokenBudget.projectedTokens(history, emptyList(), provider)
        val projected = RequestTokenBudget.projectedTokens(listOf(system) + history, listOf(tool), provider)
        val trigger = ContextBudgetPlanner.inputCapacity(3_000, 1_000)
        assertFalse(BotCostPolicy.idleCompactionDue(budget.estimate(withoutDefinitions).inputTokens, trigger))
        assertTrue(BotCostPolicy.idleCompactionDue(budget.estimate(projected).inputTokens, trigger))
    }

    @Test
    fun `usage is a snapshot and retries and continuations replace it`() {
        val budget = RequestTokenBudget()
        val abandoned = budget.startAttempt(600)
        abandoned.observe(TokenUsage(promptTokens = 9_000))
        assertNull(budget.estimate(600).providerUsage)

        val retry = budget.startAttempt(600)
        retry.observe(TokenUsage(promptTokens = 8_000))
        retry.reset()
        retry.observe(TokenUsage(promptTokens = 700))
        retry.observe(TokenUsage(promptTokens = 750, completionTokens = 100, totalTokens = 850))
        retry.observe(TokenUsage(completionTokens = 120))
        retry.complete()
        retry.complete()
        assertEquals(800, budget.estimate(650).inputTokens)

        val continuation = budget.startAttempt(800)
        continuation.observe(TokenUsage(promptTokens = 950, completionTokens = 900))
        continuation.complete()
        assertEquals(970, budget.estimate(820).inputTokens)
    }

    @Test
    fun `provider prompt usage wins and missing reports use a marked estimate`() {
        val budget = RequestTokenBudget()
        val usage = TokenUsage(promptTokens = 900, completionTokens = 3_000, totalTokens = 3_900)
        budget.startAttempt(600).apply {
            observe(usage)
            complete()
        }
        assertEquals(RequestTokenEstimate(940, usage, true), budget.estimate(640))
        budget.startAttempt(640).complete()
        assertEquals(RequestTokenEstimate(670, null, true), budget.estimate(670))
        budget.reset()
        assertEquals(RequestTokenEstimate(200, null, true), budget.estimate(200))
    }

    @Test
    fun `usage carries across appended messages but never across a replaced prefix`() {
        val budget = RequestTokenBudget()
        val history = listOf(UIMessage.user("first").id)
        val usage = TokenUsage(promptTokens = 800)
        budget.startAttempt(600, history).apply {
            observe(usage)
            complete()
        }
        val appended = history + UIMessage.user("next").id
        assertEquals(RequestTokenEstimate(850, usage, true), budget.estimate(650, appended))
        val compacted = listOf(UIMessage.user("summary").id, appended.last())
        assertEquals(RequestTokenEstimate(500, null, true), budget.estimate(500, compacted))
    }

    @Test
    fun `UI reasoning and an attachment preview do not inflate projected input`() {
        val answer = UIMessage.assistant("done")
        val withUiParts = answer.copy(parts = answer.parts + listOf(
            UIMessagePart.Reasoning("thinking ".repeat(10_000)),
            UIMessagePart.Document(url = "file:///preview.pdf", fileName = "preview.pdf"),
        ))
        val provider = ProviderSetting.OpenAI(includeHistoryReasoning = false)
        val tokens = RequestTokenBudget.projectedTokens(listOf(answer), emptyList(), provider)
        assertEquals(tokens, RequestTokenBudget.projectedTokens(listOf(withUiParts), emptyList(), provider))
        assertTrue(
            RequestTokenBudget.projectedTokens(
                listOf(withUiParts), emptyList(), provider.copy(includeHistoryReasoning = true),
            ) > tokens,
        )
    }
}
