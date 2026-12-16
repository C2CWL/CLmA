package com.clma.app.ui.hooks

import com.clma.app.ui.theme.ColorMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorModeSpecTest {
    @Test
    fun storedNamesMapBackToTheSameMode() {
        ColorMode.entries.forEach { mode ->
            assertEquals(mode, colorModeFromStoredName(mode.name))
        }
    }

    @Test
    fun missingOrUnknownNamesFollowTheSystem() {
        assertEquals(ColorMode.SYSTEM, colorModeFromStoredName(null))
        assertEquals(ColorMode.SYSTEM, colorModeFromStoredName(""))
        assertEquals(ColorMode.SYSTEM, colorModeFromStoredName("dark"))
        assertEquals(ColorMode.SYSTEM, colorModeFromStoredName("AUTO"))
    }

    @Test
    fun preferenceKeyStaysTheSame() {
        assertEquals("colorMode", COLOR_MODE_KEY)
    }
}
