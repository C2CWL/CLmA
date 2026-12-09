package com.clma.app.ui.components.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The input bar rests as a one-line pill in every chat layout (Gemini / 简洁 / 现代) and opens only
 * while focused, carrying attachments, or holding a multi-line draft.
 */
class ChatInputExpandedTest {

    @Test
    fun `empty unfocused bar stays collapsed`() {
        assertFalse(chatInputExpanded(focused = false, hasAttachments = false, multiLineDraft = false))
    }

    @Test
    fun `focus opens the bar`() {
        assertTrue(chatInputExpanded(focused = true, hasAttachments = false, multiLineDraft = false))
    }

    @Test
    fun `attachments open the bar`() {
        assertTrue(chatInputExpanded(focused = false, hasAttachments = true, multiLineDraft = false))
    }

    @Test
    fun `a multi-line draft keeps the bar open`() {
        assertTrue(chatInputExpanded(focused = false, hasAttachments = false, multiLineDraft = true))
    }
    @Test
    fun `only a real keyboard dismissal clears stale focus`() {
        assertTrue(shouldClearComposerFocusAfterIme(wasVisible = true, visible = false, focused = true))
        assertFalse(shouldClearComposerFocusAfterIme(wasVisible = false, visible = false, focused = true))
        assertFalse(shouldClearComposerFocusAfterIme(wasVisible = true, visible = true, focused = true))
        assertFalse(shouldClearComposerFocusAfterIme(wasVisible = true, visible = false, focused = false))
    }
}
