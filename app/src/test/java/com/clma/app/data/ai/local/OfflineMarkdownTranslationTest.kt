package com.clma.app.data.ai.local

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineMarkdownTranslationTest {
    @Test
    fun translatesEnglishQuoteWithoutResendingChineseAndPreservesMarkdown() = runBlocking {
        val calls = mutableListOf<String>()
        val input = "回复好了：\r\n\r\n> It works now.\r\n> Thanks!\r\n\r\nhttps://example.com/t/20"
        val result = translateOfflineMarkdown(input, "en", "zh-CN") {
            calls += it
            mapOf("It works now." to "现在可以用了。", "Thanks!" to "谢谢！").getValue(it)
        }
        assertEquals(listOf("It works now.", "Thanks!"), calls)
        assertEquals("回复好了：\r\n\r\n> 现在可以用了。\r\n> 谢谢！\r\n\r\nhttps://example.com/t/20", result)
    }

    @Test
    fun keepsCodeImageAndUrlAndTranslatesLinkLabel() = runBlocking {
        val input = "```sh\necho hello\n```\n> `code` [Read](https://a.example) ![photo](https://a.example/i.png)"
        val result = translateOfflineMarkdown(input, "en", "zh-Hans") {
            assertEquals("Read", it)
            "阅读"
        }
        assertEquals("```sh\necho hello\n```\n> `code` [阅读](https://a.example) ![photo](https://a.example/i.png)", result)
    }

    @Test
    fun equalLanguageDoesNotInferOrInvokeEngine() = runBlocking {
        assertEquals("same", translateOfflineMarkdown("same", "zh-Hans", "zh-CN") { error("Unexpected call") })
    }
}
