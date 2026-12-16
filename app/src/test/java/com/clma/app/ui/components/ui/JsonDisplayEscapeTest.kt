package com.clma.app.ui.components.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class JsonDisplayEscapeTest {
    @Test
    fun escapesControlCharactersAndBackslash() {
        assertEquals("a\\\\b\\nc\\rd\\te", escapeJsonStringForDisplay("a\\b\nc\rd\te"))
    }

    @Test
    fun leavesOtherCharactersAlone() {
        assertEquals("hello \"q\" 中文", escapeJsonStringForDisplay("hello \"q\" 中文"))
    }
}
