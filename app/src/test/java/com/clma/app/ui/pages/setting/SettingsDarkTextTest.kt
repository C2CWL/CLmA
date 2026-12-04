package com.clma.app.ui.pages.setting

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.clma.app.ui.theme.SettingsDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDarkTextTest {
    @Test
    fun `OLED blacks out the page without affecting light mode or dark cards`() {
        assertEquals(Color.Black, SettingsDesign.page(dark = true, oled = true))
        assertEquals(SettingsDesign.DarkPage, SettingsDesign.page(dark = true, oled = false))
        assertEquals(SettingsDesign.LightPage, SettingsDesign.page(dark = false, oled = true))
        assertNotEquals(SettingsDesign.DarkCard, SettingsDesign.DarkPage)
    }

    @Test
    fun `settings text meets normal text contrast on page and cards`() {
        for (background in listOf(Color.Black, SettingsDesign.DarkPage, SettingsDesign.DarkCard)) {
            assertContrast(SettingsDesign.DarkPrimary, background)
            assertContrast(SettingsDesign.DarkSecondary, background)
        }
        for (background in listOf(SettingsDesign.LightPage, SettingsDesign.LightCard)) {
            assertContrast(SettingsDesign.LightPrimary, background)
            assertContrast(SettingsDesign.LightSecondary, background)
        }
    }

    private fun assertContrast(text: Color, background: Color) {
        val high = maxOf(text.luminance(), background.luminance())
        val low = minOf(text.luminance(), background.luminance())
        assertTrue("Low text contrast: ${(high + 0.05) / (low + 0.05)}", (high + 0.05) / (low + 0.05) >= 4.5)
    }
}
