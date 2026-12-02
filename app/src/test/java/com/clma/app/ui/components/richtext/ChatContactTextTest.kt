package com.clma.app.ui.components.richtext

import androidx.compose.ui.text.buildAnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ChatContactTextTest {
    private val token = "[CLMA_EMAIL_${"a".repeat(24)}]"
    private val email = "sample@example.test"
    private val aliases = mapOf(token to email)

    @Test
    fun `partial streamed token is untouched until the complete token arrives`() {
        for (split in 1 until token.length) {
            val prefix = token.take(split)
            assertEquals(prefix, prefix.restoreChatContacts(aliases))
            assertEquals(email, (prefix + token.drop(split)).restoreChatContacts(aliases))
        }
    }

    @Test
    fun `visible replacement is not interactive and link destination of the remaining text is unchanged`() {
        val url = "https://example.test/fixture?value=$token"
        val raw = buildAnnotatedString { withSelectableLink(url) { append("$token next") } }
        val visible = raw.restoreChatContacts(aliases)
        assertEquals("$email next", visible.text)
        assertNull(visible.linkAt(0))
        assertNull(visible.linkAt(email.lastIndex))
        assertEquals(url, visible.linkAt(email.length + 1))
        assertEquals("$token next", raw.text)
        assertSame(raw, raw.restoreChatContacts(emptyMap()))
    }
}
