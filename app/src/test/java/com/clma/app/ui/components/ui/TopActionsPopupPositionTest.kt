package com.clma.app.ui.components.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class TopActionsPopupPositionTest {
    private val position = TopActionsPopupPosition(gap = 6, margin = 8)
    private val window = IntSize(360, 640)
    private val menu = IntSize(200, 100)

    @Test
    fun alignsBelowTrailingButton() {
        assertEquals(
            IntOffset(140, 86),
            position.calculatePosition(IntRect(300, 40, 340, 80), window, LayoutDirection.Ltr, menu),
        )
    }

    @Test
    fun mirrorsTrailingAlignment() {
        assertEquals(
            IntOffset(20, 86),
            position.calculatePosition(IntRect(20, 40, 60, 80), window, LayoutDirection.Rtl, menu),
        )
    }

    @Test
    fun flipsAboveIfThereIsNotEnoughSpaceBelow() {
        assertEquals(
            IntOffset(140, 474),
            position.calculatePosition(IntRect(300, 580, 340, 620), window, LayoutDirection.Ltr, menu),
        )
    }

    @Test
    fun clampsToVisibleWindowOnSmallScreens() {
        assertEquals(
            IntOffset(0, 0),
            position.calculatePosition(IntRect(20, 16, 50, 46), IntSize(150, 80), LayoutDirection.Ltr, menu),
        )
    }
}
