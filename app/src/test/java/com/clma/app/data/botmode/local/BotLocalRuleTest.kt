package com.clma.app.data.botmode.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BotLocalRuleTest {
    private val rule = BotLocalRule("rule", "com.example.inbox", "order", "shipped", "Summarize")

    @Test
    fun `requires the exact package and both case insensitive filters`() {
        assertTrue(rule.matches("com.example.inbox", "New ORDER", "Has SHIPPED today"))
        assertFalse(rule.matches("com.example.inbox.other", "New order", "Has shipped today"))
        assertFalse(rule.matches("com.example.inbox", "New invoice", "Has shipped today"))
        assertFalse(rule.matches("com.example.inbox", "New order", "Ready for pickup"))
    }

    @Test
    fun `blank filters allow any content from the selected app only`() {
        val unfiltered = rule.copy(titleContains = "", textContains = "")
        assertTrue(unfiltered.matches("com.example.inbox", "", "Different content"))
        assertFalse(unfiltered.matches("com.example.other", "", "Different content"))
        assertFalse(unfiltered.copy(enabled = false).matches("com.example.inbox", "", "Different content"))
    }
}
