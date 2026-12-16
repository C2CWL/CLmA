package com.clma.app.utils

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import org.junit.Assert.assertEquals
import org.junit.Test

class ComposeExtSpecTest {
    @Test
    fun usesUppercasePaddedRgba() {
        assertEquals("#FF0000FF", Color.Red.toCssHex())
        assertEquals("#0A12BC34", Color(0x340A12BC).toCssHex())
        assertEquals("#00000000", Color.Transparent.toCssHex())
    }

    @Test
    fun truncatesFractionalChannels() {
        val color = Color(0.5f, 0.25f, 0.75f, 1f, ColorSpaces.DisplayP3)
        assertEquals("#7F3FBFFF", color.toCssHex())
    }
}
