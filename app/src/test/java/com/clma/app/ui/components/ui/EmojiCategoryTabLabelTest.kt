package com.clma.app.ui.components.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EmojiCategoryTabLabelTest {
    @Test
    fun knownCategoriesUseRepresentativeEmoji() {
        assertEquals("😃", categoryTabLabel("Smileys & Emotion"))
        assertEquals("🐻", categoryTabLabel("Animals & Nature"))
        assertEquals("🚩", categoryTabLabel("Flags"))
    }

    @Test
    fun unknownCategoryShowsItsName() {
        assertEquals("Custom", categoryTabLabel("Custom"))
    }
}
