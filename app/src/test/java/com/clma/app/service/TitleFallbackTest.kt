package com.clma.app.service

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleFallbackTest {
    @Test
    fun `extracts local topics without copying the entire opening`() {
        val cases = mapOf(
            "CLmABug，很多时候其实，输出会中断，而且无法继续" to "CLmA 输出会中断",
            "Bug，又无法同步了，而且重试失败" to "无法同步",
            "自动标题不准确啊，现在只显示第一句" to "自动标题不准确",
            "你好，帮我看看，MyStore 同步失败" to "MyStore 同步失败",
            "ByMusicBug\n播放时闪退" to "ByMusic 播放时闪退",
            "请问，怎么设置备份？" to "怎么设置备份",
        )
        cases.forEach { (input, expected) ->
            assertEquals(input, expected, titleFallbackFrom(listOf(UIMessage.user(prompt = input))))
        }
    }

    @Test
    fun `does not split emoji at the title limit`() {
        val input = "中".repeat(17) + "🚀更多文字"
        assertEquals("中".repeat(17) + "🚀", titleFallbackFrom(listOf(UIMessage.user(prompt = input))))
    }

    @Test
    fun `uses first non-blank line of the first user message`() {
        val messages = listOf(
            UIMessage.user(prompt = "Hello there\nsecond line"),
        )

        assertEquals("Hello there", titleFallbackFrom(messages))
    }

    @Test
    fun `skips a leading assistant message`() {
        val messages = listOf(
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("Hi, how can I help?"))),
            UIMessage.user(prompt = "Fix my build error"),
        )

        assertEquals("Fix my build error", titleFallbackFrom(messages))
    }

    @Test
    fun `skips blank lines to find the first non-blank one`() {
        val messages = listOf(
            UIMessage.user(prompt = "\n   \nActual first line\nmore text"),
        )

        assertEquals("Actual first line", titleFallbackFrom(messages))
    }

    @Test
    fun `collapses internal whitespace runs to one space`() {
        val messages = listOf(
            UIMessage.user(prompt = "too    many     spaces"),
        )

        assertEquals("too many spaces", titleFallbackFrom(messages))
    }

    @Test
    fun `caps the result at TITLE_FALLBACK_MAX_CHARS`() {
        val longLine = "a".repeat(TITLE_FALLBACK_MAX_CHARS + 20)
        val messages = listOf(
            UIMessage.user(prompt = longLine),
        )

        val result = titleFallbackFrom(messages)
        assertEquals(TITLE_FALLBACK_MAX_CHARS, result?.length)
        assertEquals("a".repeat(TITLE_FALLBACK_MAX_CHARS), result)
    }

    @Test
    fun `returns null when there is no user message text`() {
        val messages = listOf(
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("only assistant text"))),
        )

        assertNull(titleFallbackFrom(messages))
    }

    @Test
    fun `returns null when there is no user message at all`() {
        assertNull(titleFallbackFrom(emptyList()))
    }

    @Test
    fun `returns null when the user message has only blank lines`() {
        val messages = listOf(
            UIMessage.user(prompt = "   \n\t\n   "),
        )

        assertNull(titleFallbackFrom(messages))
    }

    @Test
    fun `shouldWriteTitle is true when forced regardless of stored title`() {
        assertEquals(true, shouldWriteTitle(force = true, storedTitle = "Existing title"))
        assertEquals(true, shouldWriteTitle(force = true, storedTitle = ""))
    }

    @Test
    fun `shouldWriteTitle is true when not forced but stored title is blank`() {
        assertEquals(true, shouldWriteTitle(force = false, storedTitle = ""))
        assertEquals(true, shouldWriteTitle(force = false, storedTitle = "   "))
    }

    @Test
    fun `shouldWriteTitle is false when not forced and stored title is already set`() {
        assertEquals(false, shouldWriteTitle(force = false, storedTitle = "Existing title"))
    }
}
