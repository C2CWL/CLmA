package com.clma.common.http

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Characterization of the JSON expression language, written against the pre-rewrite implementation. */
class JsonExpressionCharacterizationTest {
    private val root = Json.parseToJsonElement(
        """
        {"data":{"total_credits":10.0,"total_usage":3.5,"name":"abc","flag":true,"nothing":null,
          "obj":{"k":"v"},"arr":[1,{"y":"z"},[5,6]],"numstr":"42","bad":"zz","big":1234567},
         "top":7}
        """.trimIndent()
    ).jsonObject

    private fun ev(e: String) = evaluateJsonExpr(e, root)

    @Test
    fun paths() {
        assertEquals("7", ev("top"))
        assertEquals("3.5", ev("data.total_usage"))
        assertEquals("abc", ev("data.name"))
        assertEquals("true", ev("data.flag"))
        assertEquals("", ev("data.nothing"))
        assertEquals("", ev("data.missing"))
        assertEquals("", ev("data.name.deeper"))
        assertEquals("z", ev("data.arr[1].y"))
        assertEquals("6", ev("data.arr[2][1]"))
        assertEquals("", ev("data.arr[9]"))
        assertEquals("", ev("data.name[0]"))
        assertEquals("""{"k":"v"}""", ev("data.obj"))
        assertEquals("""[1,{"y":"z"},[5,6]]""", ev("data.arr"))
        assertEquals("42", ev("data.numstr"))
        assertEquals("1234567", ev("data.big"))
    }

    // x/X are always lexed as the multiply operator, so a field named x cannot be addressed.
    @Test(expected = RuntimeException::class)
    fun fieldNamedXIsParsedAsMultiply() {
        ev("data.arr[1].y.x")
    }

    @Test
    fun literalsAndArithmetic() {
        assertEquals("3", ev("1 + 2"))
        assertEquals("6.5", ev("data.total_credits - data.total_usage"))
        assertEquals("6", ev("2 * 3"))
        assertEquals("6", ev("2 x 3"))
        assertEquals("6", ev("2 X 3"))
        assertEquals("2.5", ev("5 / 2"))
        assertEquals("7", ev("1 + 2 * 3"))
        assertEquals("9", ev("(1 + 2) * 3"))
        assertEquals("-3", ev("-3"))
        assertEquals("3", ev("+3"))
        assertEquals("-1", ev("2 - 3"))
        assertEquals("2", ev("1--1"))
        assertEquals("1.5", ev("1.5"))
    }

    @Test
    fun divisionByZeroAndNonNumericStrings() {
        assertEquals("Infinity", ev("1 / 0"))
        assertEquals("-Infinity", ev("-1 / 0"))
        assertEquals("NaN", ev("0 / 0"))
        assertEquals("5", ev("data.bad + 5"))
        assertEquals("47", ev("data.numstr + 5"))
        assertEquals("10", ev("data.obj + 10"))
    }

    @Test
    fun concatenation() {
        assertEquals("abc7", ev("""data.name ++ top"""))
        assertEquals("n=3.5", ev(""""n=" ++ data.total_usage"""))
        assertEquals("a\nb", ev(""""a\n" ++ "b""""))
        assertEquals("tab\there", ev(""""tab\there""""))
        assertEquals("q\"q", ev(""""q\"q""""))
        assertEquals("back\\slash", ev(""""back\\slash""""))
        assertEquals("3x", ev("""1 + 2 ++ "x""""))
        assertEquals("12", ev(""""1" ++ 2"""))
        assertEquals("""{"k":"v"}!""", ev("""data.obj ++ "!""""))
    }

    @Test
    fun validity() {
        assertTrue(isJsonExprValid("data.total_credits - data.total_usage"))
        assertTrue(isJsonExprValid("a.b[0].c"))
        assertFalse(isJsonExprValid(""))
        assertFalse(isJsonExprValid("1 +"))
        assertFalse(isJsonExprValid("(1 + 2"))
        assertFalse(isJsonExprValid(""""unterminated"""))
        assertFalse(isJsonExprValid("1 2"))
        assertFalse(isJsonExprValid("a."))
        assertFalse(isJsonExprValid("@"))
        assertFalse(isJsonExprValid("a[b]"))
        val r = parseExpression("1+1")
        assertTrue(r.success)
        assertTrue(r.expr != null)
        assertEquals(null, r.errorMessage)
        val bad = parseExpression("@")
        assertFalse(bad.success)
        assertEquals(null, bad.expr)
        assertTrue(bad.errorMessage!!.contains("Unexpected character"))
    }

    @Test(expected = RuntimeException::class)
    fun evaluateThrowsOnInvalidSyntax() {
        ev("1 +")
    }
}
