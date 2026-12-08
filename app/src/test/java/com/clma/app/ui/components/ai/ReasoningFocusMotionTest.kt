package com.clma.app.ui.components.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReasoningFocusMotionTest {
    @Test
    fun expandedComposerAnchorsAboveItsTopNotItsInnerButton() {
        assertEquals(572, reasoningFocusPopupY(700, 790, 900, 120, 8, 10))
        assertEquals(662, reasoningFocusPopupY(null, 790, 900, 120, 8, 10))
        assertEquals(10, reasoningFocusPopupY(40, 790, 900, 120, 8, 10))
    }

    @Test
    fun visualDragIsContinuousAndMirrorsWithoutChangingDiscreteStops() {
        assertEquals(.7f, reasoningDragPosition(12f, 60f, 6, false)!!, .0001f)
        assertEquals(4.3f, reasoningDragPosition(12f, 60f, 6, true)!!, .0001f)
        assertEquals(0f, reasoningDragPosition(-5f, 60f, 6, false)!!, 0f)
        assertEquals(5f, reasoningDragPosition(90f, 60f, 6, false)!!, 0f)
        assertNull(reasoningDragPosition(Float.NaN, 60f, 6, false))
    }
}
