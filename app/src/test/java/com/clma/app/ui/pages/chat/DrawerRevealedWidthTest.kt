package com.clma.app.ui.pages.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerRevealedWidthTest {
    @Test
    fun `push follows the revealed sheet width`() {
        assertEquals(0f, drawerRevealedWidthPx(-300f, -300f), 0f)
        assertEquals(50f, drawerRevealedWidthPx(-250f, -300f), 0f)
        assertEquals(300f, drawerRevealedWidthPx(0f, -300f), 0f)
    }

    @Test
    fun `width is bounded and safe before anchors are measured`() {
        assertEquals(0f, drawerRevealedWidthPx(Float.NaN, Float.NaN), 0f)
        assertEquals(0f, drawerRevealedWidthPx(0f, 0f), 0f)
        assertEquals(0f, drawerRevealedWidthPx(-320f, -300f), 0f)
        assertEquals(300f, drawerRevealedWidthPx(10f, -300f), 0f)
    }
}
