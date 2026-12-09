package com.clma.app.ui.components.ai

import com.clma.ai.core.ReasoningLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class ReasoningTierMarkTest {
    @Test
    fun `seven tiers have unique stable badges`() {
        assertEquals(
            listOf("Off", "Auto", "Low", "Mid", "High", "Ultra", "Max"),
            ReasoningLevel.entries.map { it.tierBadge() },
        )
    }
}
