package com.clma.app.utils

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.IllegalFormatConversionException
import java.util.Locale

class StringUtilsSpecTest {
    private lateinit var originalLocale: Locale

    @Before
    fun setLocale() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun formEncodingDistinguishesSpacesAndPlusSigns() {
        val encoded = "a+b%2B%2F%C3%A9"
        assertEquals(encoded, "a b+/é".urlEncode())
        assertEquals("a b+/é", encoded.urlDecode())
    }

    @Test
    fun base64UsesStandardAlphabetAndPadding() {
        assertEquals("Pj4+Pz8/", ">>>???".base64Encode())
        assertEquals("w6k=", "é".base64Encode())
        assertEquals("é", "w6k=".base64Decode())
        assertEquals("YQ==", "a".base64Encode())
        assertEquals("", "".base64Decode())
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidBase64Throws() {
        "!!!!".base64Decode()
    }

    @Test
    fun html4EntitiesLeaveApostrophesAlone() {
        val plain = "<\"é\" & '>"
        val escaped = "&lt;&quot;&eacute;&quot; &amp; '&gt;"
        assertEquals(escaped, plain.escapeHtml())
        assertEquals(plain, escaped.unescapeHtml())
    }

    @Test
    fun fixedPrecisionPreservesReceiverType() {
        val number: Number = 3.25
        assertEquals("3", number.toFixed())
        assertEquals("3.250", number.toFixed(3))
        assertEquals("2", 1.75f.toFixed())
        assertEquals("1.50", 1.5f.toFixed(2))
        assertEquals("2", 1.75.toFixed())
        assertEquals("1.5", 1.5.toFixed(1))
    }

    @Test(expected = IllegalFormatConversionException::class)
    fun integerCannotUseFloatingPointFormat() {
        42.toFixed()
    }

    @Test(expected = IllegalFormatConversionException::class)
    fun longCannotUseFloatingPointFormat() {
        42L.toFixed(2)
    }

    @Test
    fun decimalSeparatorFollowsLocale() {
        Locale.setDefault(Locale.GERMANY)
        assertEquals("1,50", 1.5.toFixed(2))
        assertEquals("1,5K", 1500.formatNumber())
        assertEquals("1,50 KB", 1536L.fileSizeToString())
    }

    @Test
    fun placeholdersAreLiteralAndSequential() {
        val template = "{a.} {a.} {ab}"
        assertEquals(template, template.applyPlaceholders())
        assertEquals(
            "\$1 \$1 {ab}",
            template.applyPlaceholders("a." to "{b}", "b" to "\$1"),
        )
        assertEquals("{b}", "{a}".applyPlaceholders("b" to "x", "a" to "{b}"))
    }

    @Test
    fun binarySizesAdjustPrecisionAndStopAtTerabytes() {
        val cases = mapOf(
            -1024L to "-1024 B",
            0L to "0 B",
            1023L to "1023 B",
            1024L to "1.00 KB",
            1536L to "1.50 KB",
            10240L to "10.0 KB",
            102400L to "100 KB",
            153600L to "150 KB",
            1048576L to "1.00 MB",
            (1L shl 30) to "1.00 GB",
            (1L shl 40) to "1.00 TB",
            (1L shl 51) to "2048 TB",
        )
        for ((bytes, expected) in cases) assertEquals(expected, bytes.fileSizeToString())
    }

    @Test
    fun compactNumbersSelectSuffixBeforeRounding() {
        val cases = mapOf(
            Int.MIN_VALUE to "-2147483648",
            -999 to "-999",
            0 to "0",
            999 to "999",
            1000 to "1K",
            1234 to "1.2K",
            1500 to "1.5K",
            2000 to "2K",
            -2500 to "-2.5K",
            999_950 to "1000.0K",
            1_000_000 to "1M",
            1_500_000 to "1.5M",
            -3_000_000 to "-3M",
            1_000_000_000 to "1B",
            Int.MAX_VALUE to "2.1B",
        )
        for ((value, expected) in cases) assertEquals(expected, value.formatNumber())
    }

    @Test
    fun quotesAreGroupedByKindAndKeepInnerWhitespace() {
        val text = "『f』「e」'd' \"c\" ‘b’ “ a ”“a\n2”"
        assertEquals(listOf(" a ", "a\n2", "b", "c", "d", "e", "f"), text.extractQuotedContent())
        val reversed = "'b' then “a”"
        assertEquals(listOf("a", "b"), reversed.extractQuotedContent())
        assertEquals("a\nb", reversed.extractQuotedContentAsText())
        assertEquals("a / b", reversed.extractQuotedContentAsText(" / "))
    }

    @Test
    fun quotesStopAtFirstCloserAndSkipEmptyOrIncompletePairs() {
        assertEquals(listOf("a“b", "x", "y"), "“a“b”c”'x''y'".extractQuotedContent())
        val text = "“ ”''「\n」『unfinished"
        assertEquals(emptyList<String>(), text.extractQuotedContent())
        assertNull(text.extractQuotedContentAsText())
    }

    @Test
    fun parenthesesUseLeftmostMatchWithoutNesting() {
        assertEquals("ad)", "a(b(c)d)".removeBracketedContent())
        assertEquals("ab", "  a(x）y)（z\n）b  ".removeBracketedContent())
        assertEquals("ac)", "a（b(x）c)".removeBracketedContent())
        assertEquals("a(b", " a(b ".removeBracketedContent())
        assertNull(" () （text） ".removeBracketedContent())
        assertNull(" \n ".removeBracketedContent())
    }
}
