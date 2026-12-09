package com.clma.app.ui.components.ai

import com.clma.ai.core.ReasoningLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class ReasoningTierMarkTest {
    @Test
    fun `seven tiers have unique stable badges`() {
        assertEquals(
            listOf("0", "A", "1", "2", "3", "4", "5"),
            ReasoningLevel.entries.map { it.tierBadge() },
        )
    }
}
