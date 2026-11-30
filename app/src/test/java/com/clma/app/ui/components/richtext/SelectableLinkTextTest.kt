package com.clma.app.ui.components.richtext

import androidx.compose.ui.text.buildAnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectableLinkTextTest {
    @Test
    fun `link annotation resolves inside label but not outside`() {
        val text = buildAnnotatedString {
            append("见 ")
            withSelectableLink("https://github.com/C2CWL/CLmA/pull/466") {
                append("https://github.com/C2CWL/CLmA/pull/466")
            }
            append(" 详情")
        }

        assertEquals("https://github.com/C2CWL/CLmA/pull/466", text.linkAt(2))
        assertEquals("https://github.com/C2CWL/CLmA/pull/466", text.linkAt(text.length - 4))
        assertNull(text.linkAt(0))
        assertNull(text.linkAt(text.length - 1))
    }

    @Test
    fun `markdown label keeps url target`() {
        val text = buildAnnotatedString {
            append("PR ")
            withSelectableLink("https://github.com/C2CWL/CLmA/pull/466") { append("PR 466") }
        }

        assertEquals("https://github.com/C2CWL/CLmA/pull/466", text.linkAt(3))
        assertEquals("https://github.com/C2CWL/CLmA/pull/466", text.linkAt(8))
        assertNull(text.linkAt(1))
    }
}
