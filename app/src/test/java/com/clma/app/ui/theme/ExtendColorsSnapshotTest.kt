package com.clma.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/** Snapshot of the extended colour scales, taken from the previous Color.kt before the rewrite. */
class ExtendColorsSnapshotTest {
    private fun scale(c: ExtendColors): List<Color> = listOf(
        c.red1, c.red2, c.red3, c.red4, c.red5, c.red6, c.red7, c.red8, c.red9, c.red10,
        c.orange1, c.orange2, c.orange3, c.orange4, c.orange5, c.orange6, c.orange7, c.orange8, c.orange9, c.orange10,
        c.green1, c.green2, c.green3, c.green4, c.green5, c.green6, c.green7, c.green8, c.green9, c.green10,
        c.blue1, c.blue2, c.blue3, c.blue4, c.blue5, c.blue6, c.blue7, c.blue8, c.blue9, c.blue10,
        c.gray1, c.gray2, c.gray3, c.gray4, c.gray5, c.gray6, c.gray7, c.gray8, c.gray9, c.gray10,
    )

    @Test
    fun lightExtendedColorsAreUnchanged() {
        val expected = listOf(
            Color(255, 236, 232), Color(253, 205, 197), Color(251, 172, 163), Color(249, 137, 129), Color(247, 101, 96),
            Color(245, 63, 63), Color(203, 39, 45), Color(161, 21, 30), Color(119, 8, 19), Color(77, 0, 10),
            Color(255, 247, 232), Color(255, 228, 186), Color(255, 207, 139), Color(255, 182, 93), Color(255, 154, 46),
            Color(255, 125, 0), Color(210, 95, 0), Color(166, 69, 0), Color(121, 46, 0), Color(77, 27, 0),
            Color(232, 255, 234), Color(175, 240, 181), Color(123, 225, 136), Color(76, 210, 99), Color(35, 195, 67),
            Color(0, 180, 42), Color(0, 154, 41), Color(0, 128, 38), Color(0, 102, 34), Color(0, 77, 28),
            Color(232, 247, 255), Color(195, 231, 254), Color(159, 212, 253), Color(123, 192, 252), Color(87, 169, 251),
            Color(52, 145, 250), Color(32, 108, 207), Color(17, 75, 163), Color(6, 48, 120), Color(0, 26, 77),
            Color(247, 248, 250), Color(242, 243, 245), Color(229, 230, 235), Color(201, 205, 212), Color(169, 174, 184),
            Color(134, 144, 156), Color(107, 119, 133), Color(78, 89, 105), Color(39, 46, 59), Color(29, 33, 41),
        )
        assertEquals(expected, scale(lightExtendColors()))
    }

    @Test
    fun darkExtendedColorsAreUnchanged() {
        val expected = listOf(
            Color(77, 0, 10), Color(119, 6, 17), Color(161, 22, 31), Color(203, 46, 52), Color(245, 78, 78),
            Color(247, 105, 101), Color(249, 141, 134), Color(251, 176, 167), Color(253, 209, 202), Color(255, 240, 236),
            Color(77, 27, 0), Color(121, 48, 4), Color(166, 75, 10), Color(210, 105, 19), Color(255, 141, 31),
            Color(255, 150, 38), Color(255, 179, 87), Color(255, 205, 135), Color(255, 227, 184), Color(255, 247, 232),
            Color(0, 77, 28), Color(4, 102, 37), Color(10, 128, 45), Color(18, 154, 55), Color(29, 180, 64),
            Color(39, 195, 70), Color(80, 210, 102), Color(126, 225, 139), Color(178, 240, 183), Color(235, 255, 236),
            Color(0, 26, 77), Color(5, 47, 120), Color(19, 76, 163), Color(41, 113, 207), Color(70, 154, 250),
            Color(90, 170, 251), Color(125, 193, 252), Color(161, 213, 253), Color(198, 232, 254), Color(234, 248, 255),
            Color(23, 23, 26), Color(46, 46, 48), Color(72, 72, 73), Color(95, 95, 96), Color(120, 120, 122),
            Color(146, 146, 147), Color(171, 171, 172), Color(197, 197, 197), Color(223, 223, 223), Color(246, 246, 246),
        )
        assertEquals(expected, scale(darkExtendColors()))
    }

}
