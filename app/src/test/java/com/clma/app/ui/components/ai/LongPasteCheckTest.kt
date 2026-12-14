package com.clma.app.ui.components.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LongPasteCheckTest {
    @Test fun `normal typing never triggers the paste diff`() {
        assertFalse(mayBeLongPaste(oldLength = 100, newLength = 101, threshold = 800))
        assertFalse(mayBeLongPaste(oldLength = 100, newLength = 100, threshold = 800))
        assertFalse(mayBeLongPaste(oldLength = 100, newLength = 40, threshold = 800))
    }

    @Test fun `growth at the threshold is not a paste but beyond it is`() {
        assertFalse(mayBeLongPaste(oldLength = 0, newLength = 800, threshold = 800))
        assertTrue(mayBeLongPaste(oldLength = 0, newLength = 801, threshold = 800))
        assertTrue(mayBeLongPaste(oldLength = 500, newLength = 2000, threshold = 800))
    }
}
