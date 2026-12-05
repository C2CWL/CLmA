package com.clma.app.ui.components.message

import org.junit.Assert.assertEquals
import org.junit.Test

class MessageActionFooterPlacementTest {
    @Test
    fun `first reply keeps actions and usage on the same row`() {
        val placement = messageActionFooterPlacement(328, 192, 32, 100, 24, 4)
        assertEquals(MessageActionFooterPlacement(32, 0, 4), placement)
    }

    @Test
    fun `regenerated reply wraps the entire usage chip instead of clipping it`() {
        val placement = messageActionFooterPlacement(328, 250, 32, 100, 24, 4)
        assertEquals(MessageActionFooterPlacement(60, 0, 36), placement)
    }

    @Test
    fun `wide screens keep the branch selector and usage on the same row`() {
        val placement = messageActionFooterPlacement(354, 250, 32, 100, 24, 4)
        assertEquals(MessageActionFooterPlacement(32, 0, 4), placement)
    }

    @Test
    fun `large text is centered when the taller usage chip still fits`() {
        val placement = messageActionFooterPlacement(390, 230, 32, 140, 40, 4)
        assertEquals(MessageActionFooterPlacement(40, 4, 0), placement)
    }

    @Test
    fun `no usage label leaves no empty line even when actions wrap`() {
        val placement = messageActionFooterPlacement(240, 240, 68, 0, 0, 4)
        assertEquals(MessageActionFooterPlacement(68, 0, 0), placement)
    }
}
