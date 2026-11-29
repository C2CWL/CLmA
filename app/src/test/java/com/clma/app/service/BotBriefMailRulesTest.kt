package com.clma.app.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BotBriefMailRulesTest {
    @Test
    fun `unread and starred emails are included by default`() {
        val rules = BotBriefMailRules(includeUnread = true, keywords = "")
        assertTrue(rules.matches("Sender", "Message", unread = true, flagged = false))
        assertTrue(rules.matches("Sender", "Message", unread = false, flagged = true))
        assertFalse(rules.matches("Sender", "Message", unread = false, flagged = false))
    }

    @Test
    fun `keywords match sender or subject while unread can be disabled`() {
        val rules = BotBriefMailRules(includeUnread = false, keywords = " alice@example.com， invoice,\n 截止")
        assertTrue(rules.matches("Alice <ALICE@example.com>", "Hello", unread = false, flagged = false))
        assertTrue(rules.matches("Sender", "Invoice 123", unread = false, flagged = false))
        assertTrue(rules.matches("Sender", "报名截止", unread = false, flagged = false))
        assertFalse(rules.matches("Sender", "Hello", unread = true, flagged = false))
        assertTrue(rules.matches("Sender", "Hello", unread = false, flagged = true))
    }

    @Test
    fun `empty keyword entries never match`() {
        val rules = BotBriefMailRules(includeUnread = false, keywords = " ,\n， ")
        assertFalse(rules.matches("Sender", "Message", unread = true, flagged = false))
    }
}
