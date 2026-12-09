package com.clma.app.ui.components.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSettingsSliderTest {
    @Test
    fun smallArrowIncrementsAdvanceIntegerSnappedSettings() {
        val range = 1f..5f
        val snap: (Float) -> Float = { snapToInt(it, range) }
        assertEquals(4f, nextSettingsSliderValue(3f, range, 0, 1, snap), 0f)
        assertEquals(2f, nextSettingsSliderValue(3f, range, 0, -1, snap), 0f)
        assertEquals(5f, nextSettingsSliderValue(5f, range, 0, 1, snap), 0f)
    }

    @Test
    fun steppedSettingsKeepTheDiscreteIncrement() {
        assertEquals(0.75f, nextSettingsSliderValue(0.5f, 0f..1f, 3, 1) { it }, 0f)
        assertEquals(0.25f, nextSettingsSliderValue(0.5f, 0f..1f, 3, -1) { it }, 0f)
    }
}
