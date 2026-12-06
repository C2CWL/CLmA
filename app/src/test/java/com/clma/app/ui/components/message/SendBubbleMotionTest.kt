package com.clma.app.ui.components.message

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SendBubbleMotionTest {
    private val composer = Rect(12f, 600f, 360f, 652f)
    private val bubble = Rect(202f, 496f, 348f, 544f)

    @Test
    fun `the bubble goes from the composer to its exact destination`() {
        val start = sendBubbleFrame(composer, bubble, 0f)
        val middle = sendBubbleFrame(composer, bubble, 0.5f)
        val end = sendBubbleFrame(composer, bubble, 1f)
        assertEquals(composer.right, start.origin.x + bubble.width * start.scale, 0.01f)
        assertEquals(composer.center.y, start.origin.y + bubble.height * start.scale / 2f, 0.01f)
        assertEquals(start.origin + (bubble.topLeft - start.origin) * 0.5f, middle.origin)
        assertEquals(bubble.topLeft, end.origin)
        assertEquals(1f, end.scale, 0f)
    }

    @Test
    fun `a wide bubble does not start beyond the composer left edge`() {
        val oversized = Rect(Offset.Zero, androidx.compose.ui.geometry.Size(600f, 160f))
        val start = sendBubbleFrame(composer, oversized, 0f)
        assertTrue(start.origin.x >= composer.left)
        assertEquals(0.72f, start.scale, 0f)
    }
}
