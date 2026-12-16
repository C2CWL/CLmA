package com.clma.app.ui.components.table

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class TableWidthsTest {
    @Test fun lastColumnGetsRemainder() {
        val widths = intArrayOf(2, 3, 2)
        stretchColumns(widths, 11)
        assertArrayEquals(intArrayOf(3, 4, 4), widths)
        stretchColumns(widths, 8)
        assertArrayEquals(intArrayOf(3, 4, 4), widths)
    }

    @Test fun emptyWidthsStayZero() {
        val widths = IntArray(2)
        stretchColumns(widths, 20)
        assertArrayEquals(IntArray(2), widths)
    }
}
