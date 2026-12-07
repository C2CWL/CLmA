package com.clma.app.data.ai.transformers

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Instant

class ThinkTagTransformerTest {
    private val now = Instant.parse("2026-08-20T00:00:00Z")

    @Test
    fun `think tag at start should be converted to reasoning`() {
        val result = transform("<think>reason</think>answer")

        assertEquals("reason", result.parts.filterIsInstance<UIMessagePart.Reasoning>().single().reasoning)
        assertEquals("answer", result.parts.filterIsInstance<UIMessagePart.Text>().single().text)
        assertEquals(now, result.parts.filterIsInstance<UIMessagePart.Reasoning>().single().finishedAt)
    }

    @Test
    fun `think tag in visible answer should be preserved`() {
        val text = "The literal `<think>` tag should stay visible."

        assertEquals(listOf(UIMessagePart.Text(text)), transform(text).parts)
    }

    @Test
    fun `native reasoning should prevent fallback tag parsing`() {
        val nativeReasoning = UIMessagePart.Reasoning("native reasoning")
        val text = UIMessagePart.Text("answer mentions <think> without a closing tag")
        val message = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(nativeReasoning, text),
        )

        val result = listOf(message).transformThinkTags(now, generationFinished = true).single()

        assertEquals(listOf(nativeReasoning, text), result.parts)
    }

    @Test
    fun `blank reasoning part should still extract think tag from text`() {
        val blankReasoning = UIMessagePart.Reasoning("", finishedAt = null)
        val text = UIMessagePart.Text("<think>extracted reason</think>visible answer")
        val message = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(blankReasoning, text),
        )

        val result = listOf(message).transformThinkTags(now, generationFinished = true).single()

        assertEquals("extracted reason", result.parts.filterIsInstance<UIMessagePart.Reasoning>().single().reasoning)
        assertEquals("visible answer", result.parts.filterIsInstance<UIMessagePart.Text>().single().text)
        assertEquals(now, result.parts.filterIsInstance<UIMessagePart.Reasoning>().single().finishedAt)
    }

    @Test
    fun `closed think tag at start of text should merge when native reasoning also present`() {
        val nativeReasoning = UIMessagePart.Reasoning("step 1")
        val text = UIMessagePart.Text("<think>step 2</think>final answer")
        val message = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(nativeReasoning, text),
        )

        val result = listOf(message).transformThinkTags(now, generationFinished = true).single()

        assertEquals("step 1\n\nstep 2", result.parts.filterIsInstance<UIMessagePart.Reasoning>().single().reasoning)
        assertEquals("final answer", result.parts.filterIsInstance<UIMessagePart.Text>().single().text)
    }

    @Test
    fun `later think tags should remain visible`() {
        val result = transform("<think>reason</think>answer <think>literal")

        assertEquals("reason", result.parts.filterIsInstance<UIMessagePart.Reasoning>().single().reasoning)
        assertEquals("answer <think>literal", result.parts.filterIsInstance<UIMessagePart.Text>().single().text)
    }

    @Test
    fun `think tag in a later text part should be preserved`() {
        val parts = listOf(
            UIMessagePart.Text("visible answer"),
            UIMessagePart.Text("<think>literal"),
        )
        val message = UIMessage(role = MessageRole.ASSISTANT, parts = parts)

        val result = listOf(message).transformThinkTags(now, generationFinished = true).single()

        assertEquals(parts, result.parts)
    }

    @Test
    fun `unclosed prefix tag should remain unfinished while streaming`() {
        val message = UIMessage.assistant("<think>reason in progress")

        val result = listOf(message).transformThinkTags(now, generationFinished = false).single()

        assertEquals("reason in progress", result.parts.filterIsInstance<UIMessagePart.Reasoning>().single().reasoning)
        assertNull(result.parts.filterIsInstance<UIMessagePart.Reasoning>().single().finishedAt)
    }

    @Test
    fun `generation finish should close reasoning created by visual transform`() {
        val message = UIMessage.assistant("<think>reason in progress")
        val visualResult = listOf(message).transformThinkTags(now, generationFinished = false)

        val finishedResult = visualResult.transformThinkTags(now, generationFinished = true).single()

        assertEquals(now, finishedResult.parts.filterIsInstance<UIMessagePart.Reasoning>().single().finishedAt)
    }

    @Test
    fun `a new tool round can have separate reasoning without rewriting prior answers`() {
        val firstAnswer = UIMessagePart.Text("First answer")
        val tool = UIMessagePart.Tool(toolCallId = "fixture", toolName = "fixture", input = "{}")
        val parts = listOf(
            firstAnswer, tool, UIMessagePart.Reasoning("native continuation"),
            UIMessagePart.Text("<think>tagged continuation</think>Second answer"),
            UIMessagePart.Text("<think>literal example"),
        )
        val result = listOf(UIMessage(role = MessageRole.ASSISTANT, parts = parts))
            .transformThinkTags(now, generationFinished = true).single().parts

        assertEquals(firstAnswer, result[0])
        assertEquals(tool, result[1])
        assertEquals("native continuation\n\ntagged continuation",
            (result[2] as UIMessagePart.Reasoning).reasoning)
        assertEquals(UIMessagePart.Text("Second answer"), result[3])
        assertEquals(parts.last(), result.last())
    }

    @Test
    fun `an explicitly tagged live continuation stays out of the answer`() {
        val message = UIMessage(role = MessageRole.ASSISTANT, parts = listOf(
            UIMessagePart.Reasoning("native"),
            UIMessagePart.Text("<think>tagged but not finished"),
        ))
        val parts = listOf(message).transformThinkTags(now, generationFinished = false).single().parts
        assertEquals("native\n\ntagged but not finished",
            parts.filterIsInstance<UIMessagePart.Reasoning>().single().reasoning)
        assertEquals("", parts.filterIsInstance<UIMessagePart.Text>().single().text)
    }

    private fun transform(text: String): UIMessage {
        val message = UIMessage.assistant(text)
        return listOf(message).transformThinkTags(now, generationFinished = true).single()
    }
}
