package com.clma.app.data.ai

import com.clma.app.data.ai.prompts.DEFAULT_TRANSLATION_PROMPT
import com.clma.app.data.ai.prompts.isBuiltInTranslationPrompt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class QuotedTranslationRepairTest {
    @Test
    fun repairsEnglishQuoteInChineseMessageWithoutChangingLinkOrMarkdown() = runBlocking {
        val source = """
            回复好了：

            https://example.com/comments/123

            写的是：

            > Confirmed, it works now.
            > I tested the latest test build (1.0.9.test, build 1015996).
            > Thanks for the fix.
        """.trimIndent().replace("\n", "\r\n")
        val calls = mutableListOf<String>()

        val actual = repairUntranslatedQuotes(source, source, Locale.SIMPLIFIED_CHINESE) {
            calls += it
            "已确认，现在可以用了。\n我测试了最新测试版（1.0.9.test，构建 1015996）。\n感谢修复。"
        }

        assertEquals(listOf("Confirmed, it works now.\nI tested the latest test build (1.0.9.test, build 1015996).\nThanks for the fix."), calls)
        assertEquals(
            source.substringBefore("> Confirmed") +
                "> 已确认，现在可以用了。\r\n> 我测试了最新测试版（1.0.9.test，构建 1015996）。\r\n> 感谢修复。",
            actual
        )
        assertTrue(source.contains("> Confirmed"))
    }

    @Test
    fun skipsAlreadyTranslatedQuotesAndProtectedMarkdown() = runBlocking {
        val source = """
            > This is a sentence already translated.

            > 这已经是中文。

            > Visit https://example.com to read release notes.

            > Run `make build` to build the app.

            > ```text
            > This resembles prose but is code.
            > ```

            ```markdown
            > Treat this quote as code instead.
            ```
        """.trimIndent()
        val output = source.replace("This is a sentence already translated.", "这句已经翻译好了。")
        val actual = repairUntranslatedQuotes(source, output, Locale.SIMPLIFIED_CHINESE) {
            error("Protected or already translated quote was sent for repair: $it")
        }
        assertEquals(output, actual)
    }

    @Test
    fun neverRetriesLatinTargetAndCapsDistinctQuotes() = runBlocking {
        val quote = "> Thanks for fixing the translation."
        val output = (1..5).joinToString("\n\n") { "$quote $it" }
        assertEquals(output, repairUntranslatedQuotes(output, output, Locale.ENGLISH) { error("Unexpected retry") })

        var retries = 0
        assertEquals(output, repairUntranslatedQuotes(output, output, Locale.SIMPLIFIED_CHINESE) {
            retries++
            it // A second verbatim response must not change the document.
        })
        assertEquals(3, retries)
    }

    @Test
    fun recognizesOldBuiltInButDoesNotReplaceCustomPrompt() {
        assertTrue(DEFAULT_TRANSLATION_PROMPT.contains("Markdown blockquotes"))
        assertTrue(isBuiltInTranslationPrompt(DEFAULT_TRANSLATION_PROMPT))
        val oldDefault = DEFAULT_TRANSLATION_PROMPT.lineSequence()
            .filterNot { it.startsWith("Translate all human-readable prose") }
            .joinToString("\n")
            .replace("\n\n\nPlease translate", "\n\nPlease translate")
        assertTrue(isBuiltInTranslationPrompt(oldDefault))
        assertFalse(isBuiltInTranslationPrompt("Translate everything except Markdown quotations"))
    }
}
