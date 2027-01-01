package com.clma.app.data.ai.transformers

import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coverage for [buildContextBudgetReminder] / [injectContextReminder].
 *
 * Contract: a `<context_reminder>` is produced only once the estimated request context reaches
 * the assistant's configured reminder percentage (of the model context window), and it is injected
 * as a synthetic user message at the request tail.
 *
 * Estimator facts relied on here (ContextBudgetPlanner): an ASCII string costs `ceil(len / 3)`
 * tokens, and every message adds a fixed 8-token overhead.
 */
class ContextBudgetReminderTransformerTest {

    private fun getMessageText(msg: UIMessage): String =
        msg.parts.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text }

    /** 3000 ASCII chars => ceil(3000/3) = 1000 tokens + 8 overhead = 1008. */
    private val bigMessage = "a".repeat(3000)

    @Test
    fun `below the reminder percentage returns null`() {
        val messages = listOf(UIMessage.user("short"))
        assertNull(buildContextBudgetReminder(messages, contextLength = 100_000, reminderPercent = 70))
    }

    @Test
    fun `at or above the reminder percentage returns a reminder`() {
        // contextLength 1000, 70% => trigger 700; estimate 1008 >= 700.
        val reminder = buildContextBudgetReminder(
            messages = listOf(UIMessage.user(bigMessage)),
            contextLength = 1000,
            reminderPercent = 70,
        )
        assertNotNull(reminder)
        assertTrue(reminder!!.contains("<context_reminder>"))
        assertTrue(reminder.contains("update_progress"))
        assertFalse(reminder.contains("consider calling compact_context"))
        assertTrue(reminder.contains("Do not call compact_context"))
    }

    @Test
    fun `a higher reminder percentage defers the reminder`() {
        val messages = listOf(UIMessage.user(bigMessage))
        // contextLength 3000, 70% => 2100 > estimate 1008 => still below the threshold.
        assertNull(buildContextBudgetReminder(messages, contextLength = 3000, reminderPercent = 70))
        // ... but 30% => 900 <= 1008 => fires.
        assertNotNull(buildContextBudgetReminder(messages, contextLength = 3000, reminderPercent = 30))
    }

    @Test
    fun `changing the reminder after a tool step leaves the conversation prefix untouched`() {
        val messages = listOf(UIMessage.user("first"), UIMessage.assistant("reply"), UIMessage.user("second"))
        val result = injectContextReminder(messages, "<context_reminder>x</context_reminder>")
        val toolStep = UIMessage.assistant("").copy(parts = listOf(UIMessagePart.Tool(
            toolCallId = "call-1",
            toolName = "test_tool",
            input = "{}",
            output = listOf(UIMessagePart.Text("result")),
        )))
        val next = injectContextReminder(messages + toolStep, "<context_reminder>y</context_reminder>")

        assertEquals(messages, result.dropLast(1))
        assertEquals(messages + toolStep, next.dropLast(1))
        assertSame(toolStep, next[next.lastIndex - 1])
        assertTrue(result.last().isSynthetic)
        assertTrue(next.last().isSynthetic)
        assertEquals("<context_reminder>y</context_reminder>", getMessageText(next.last()))
    }

    @Test
    fun `calibrated provider tokens override raw character estimate`() {
        // Raw estimate would be >200K tokens on 600K ASCII chars, while the provider
        // actually reported only 120K input tokens on a 200K window (95% threshold).
        val messages = listOf(UIMessage.user("a".repeat(600_000)))
        assertNull(
            buildContextBudgetReminder(
                messages = messages,
                contextLength = 200_000,
                reminderPercent = 95,
                calibratedTokens = 120_000,
            ),
        )
        val reminder = buildContextBudgetReminder(
            messages = messages,
            contextLength = 200_000,
            reminderPercent = 95,
            calibratedTokens = 195_000,
        )
        assertNotNull(reminder)
        assertTrue(reminder!!.contains("~195000 / 200000"))
        assertTrue(reminder.contains("(97%)"))
    }

    @Test
    fun `inject appends at the end when there is no user message`() {
        val messages = listOf(UIMessage.assistant("hi"))
        val result = injectContextReminder(messages, "<context_reminder>x</context_reminder>")
        assertEquals(2, result.size)
        assertEquals("hi", getMessageText(result[0]))
        assertTrue(result[1].isSynthetic)
    }
}
