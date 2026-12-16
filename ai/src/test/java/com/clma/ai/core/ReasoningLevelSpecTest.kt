package com.clma.ai.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningLevelSpecTest {
    @Test
    fun budgetsAndEfforts() {
        val expected = listOf(
            Triple(ReasoningLevel.OFF, 0, "none"),
            Triple(ReasoningLevel.AUTO, -1, "auto"),
            Triple(ReasoningLevel.LOW, 1_000, "low"),
            Triple(ReasoningLevel.MEDIUM, 2_000, "medium"),
            Triple(ReasoningLevel.HIGH, 8_000, "high"),
            Triple(ReasoningLevel.XHIGH, 16_000, "xhigh"),
            Triple(ReasoningLevel.MAX, 32_000, "max"),
        )
        for ((level, budget, effort) in expected) {
            assertEquals(budget, level.budgetTokens)
            assertEquals(effort, level.effort)
        }
        assertEquals(expected.map { it.first }, ReasoningLevel.entries.toList())
    }

    @Test
    fun enabledExceptOff() {
        assertFalse(ReasoningLevel.OFF.isEnabled)
        ReasoningLevel.entries.filter { it != ReasoningLevel.OFF }.forEach { assertTrue(it.isEnabled) }
    }

    @Test
    fun serialNamesAreStable() {
        val names = mapOf(
            ReasoningLevel.OFF to "off", ReasoningLevel.AUTO to "auto", ReasoningLevel.LOW to "low",
            ReasoningLevel.MEDIUM to "medium", ReasoningLevel.HIGH to "high", ReasoningLevel.XHIGH to "xhigh",
            ReasoningLevel.MAX to "max",
        )
        for ((level, name) in names) {
            assertEquals("\"$name\"", Json.encodeToString(ReasoningLevel.serializer(), level))
            assertEquals(level, Json.decodeFromString(ReasoningLevel.serializer(), "\"$name\""))
        }
    }

    @Test
    fun fromBudgetChoosesNearest() {
        assertEquals(ReasoningLevel.AUTO, ReasoningLevel.fromBudgetTokens(null))
        assertEquals(ReasoningLevel.AUTO, ReasoningLevel.fromBudgetTokens(-1))
        assertEquals(ReasoningLevel.AUTO, ReasoningLevel.fromBudgetTokens(-50))
        assertEquals(ReasoningLevel.OFF, ReasoningLevel.fromBudgetTokens(0))
        assertEquals(ReasoningLevel.OFF, ReasoningLevel.fromBudgetTokens(499))
        assertEquals(ReasoningLevel.OFF, ReasoningLevel.fromBudgetTokens(500))
        assertEquals(ReasoningLevel.LOW, ReasoningLevel.fromBudgetTokens(1_500))
        assertEquals(ReasoningLevel.MEDIUM, ReasoningLevel.fromBudgetTokens(1_501))
        assertEquals(ReasoningLevel.MEDIUM, ReasoningLevel.fromBudgetTokens(5_000))
        assertEquals(ReasoningLevel.HIGH, ReasoningLevel.fromBudgetTokens(5_001))
        assertEquals(ReasoningLevel.HIGH, ReasoningLevel.fromBudgetTokens(12_000))
        assertEquals(ReasoningLevel.XHIGH, ReasoningLevel.fromBudgetTokens(24_000))
        assertEquals(ReasoningLevel.MAX, ReasoningLevel.fromBudgetTokens(24_001))
        assertEquals(ReasoningLevel.MAX, ReasoningLevel.fromBudgetTokens(1_000_000))
    }
}
