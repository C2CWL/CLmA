package com.clma.app.ui.components.richtext

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownRenderingTest {
    @Test
    fun mathInsideCodeStaysLiteral() {
        val code = "`\\(x\\)`\n```\n\\[y\\]\n```"
        assertEquals("$code \$z\$", markdownSource("$code \\(z\\)", html = false))
    }

    @Test
    fun renderersDifferOnBlockWhitespaceAndRanges() {
        val source = "1~2 \\[ a \r\n  b \\]"
        assertEquals("1~2 \$\$a b\$\$", markdownSource(source, html = false))
        assertEquals("1&#126;2 \$\$ a \r\n  b \$\$", markdownSource(source, html = true))
    }

    @Test
    fun csvPreservesRaggedRowsAndFinalNewline() {
        assertEquals(
            "name,\"a,b\"\n\"a\"\"b\",\"x\ny\"\nonly\r\n",
            markdownCsv(listOf("name", "a,b"), listOf(listOf("a\"b", "x\ny"), listOf("only\r"))),
        )
    }

    @Test
    fun laterCssPropertiesOverrideEarlierOnes() {
        assertEquals(
            mapOf("color" to "Blue", "url" to "a:b"),
            markdownCss("COLOR:red; ignored; color : Blue ; url:a:b"),
        )
    }

    @Test
    fun progressUsesPositiveMaximumAndClamps() {
        assertEquals(0.25f, htmlProgressFraction("25", "0"), 0f)
        assertEquals(1f, htmlProgressFraction("9", "2"), 0f)
        assertEquals(0f, htmlProgressFraction("-1", "2"), 0f)
    }
}
