package com.clma.app.data.ai.tools

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoricalBatchRecordTest {
    @Test
    fun decodesArchivedPlanAndKeepsOutcomeOrder() {
        val input = """{"task":"old batch","instructions":"summarize","items":["a","b","c"]}"""
        val plan = HistoricalBatchRecord.parse(Json.parseToJsonElement(input))
        assertEquals(listOf("a", "b", "c"), plan?.items)
        val result = Json.decodeFromString<HistoricalBatchRecord.Result>(
            """{"items":[{"text":"first"},{"failure":"MODEL_ERROR"},{"failure":"EMPTY"}],"summary":"old summary"}""",
        )
        assertEquals(listOf(null, HistoricalBatchRecord.Failure.MODEL_ERROR, HistoricalBatchRecord.Failure.EMPTY),
            result.items.map { it.failure })
        assertEquals("first", result.items.first().text)
        assertEquals("old summary", result.summary)
        assertTrue(RetiredChatToolIds.requiresHistoricalConfirmation(HistoricalBatchRecord.NAME))
    }

    @Test
    fun rejectsMalformedEmptyAndOversizedPlans() {
        for (input in listOf(
            """{"task":"old batch","instructions":"summarize","items":[]}""",
            """{"task":"old batch","instructions":"summarize","items":[false]}""",
            """{"task":"old batch","instructions":"summarize","items":["${"a".repeat(2001)}"]}""",
        )) {
            assertNull(HistoricalBatchRecord.parse(Json.parseToJsonElement(input)))
        }
    }
}
