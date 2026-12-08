package com.clma.app.ui.components.ai

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentToneTest {
    @Test
    fun iconsStayDistinctAndLegibleInBothThemes() {
        for (darkTheme in listOf(false, true)) {
            val base = if (darkTheme) Color(0xFF1B1B1F) else Color(0xFFF2EFF5)
            val tones = AttachmentTone.entries
            assertEquals(tones.size, tones.map { it.icon(darkTheme) }.toSet().size)
            assertEquals(tones.size, tones.map { it.tile(base, darkTheme) }.toSet().size)
            for (tone in tones) {
                val icon = tone.icon(darkTheme).luminance()
                val tile = tone.tile(base, darkTheme).luminance()
                val contrast = (maxOf(icon, tile) + 0.05f) / (minOf(icon, tile) + 0.05f)
                assertTrue("$tone in dark mode = $darkTheme: contrast $contrast", contrast >= 3f)
            }
        }
    }
}
