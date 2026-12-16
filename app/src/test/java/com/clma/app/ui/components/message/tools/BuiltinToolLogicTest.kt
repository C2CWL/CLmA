package com.clma.app.ui.components.message.tools

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class BuiltinToolLogicTest {
    @Test
    fun speechPreviewTruncatesOnlyPastLimit() {
        val limit = "a".repeat(24)
        assertEquals("", speechExcerpt(null))
        assertEquals(limit, speechExcerpt(limit))
        assertEquals("$limit…", speechExcerpt(limit + "b"))
    }

    @Test
    fun usagePrefersExplicitMinutesAndTruncatesMilliseconds() {
        assertEquals(0L, usageMinutes(Json.parseToJsonElement("""{"total_minutes":0,"total_ms":120000}""")))
        assertEquals(1L, usageMinutes(Json.parseToJsonElement("""{"total_ms":119999}""")))
        assertEquals("0m", usageDuration(0))
        assertEquals("1h", usageDuration(60))
        assertEquals("1h 5m", usageDuration(65))
        assertEquals("-1m", usageDuration(-61))
    }

    @Test
    fun rangeKeepsWallTimeOrOriginalText() {
        for (suffix in listOf("", "+08:00", "+08:00[Asia/Shanghai]")) {
            assertEquals("03-09 17:05", usageTimestamp("2026-03-09T17:05$suffix"))
        }
        assertEquals("unknown", usageTimestamp("unknown"))
    }

    @Test
    fun parametersFlattenOnlyTheOuterArray() {
        val data = Json.parseToJsonElement("""["x",null,3,{"key":"v"},["y"]]""")
        assertEquals("""x, null, 3, {"key":"v"}, ["y"]""", searchParameterText(data))
    }
}
