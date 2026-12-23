package com.clma.app.data.datastore

import com.clma.app.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPickerAppearanceTest {
    @Test
    fun oldSettingsDefaultToGroupedSummary() {
        val legacy = JsonInstant.decodeFromString<DisplaySetting>("""{"showModelIcon":false}""")
        assertFalse(legacy.showModelIcon)
        assertEquals(PickerPreset.IOS, legacy.modelPicker.preset)
        val style = legacy.modelPicker.resolve()
        assertEquals(PickerLayout.GROUPED, style.layout)
        assertEquals(PickerCapabilities.SUMMARY, style.capabilities)
        assertTrue(style.showLogo)
    }

    @Test
    fun choosingAnotherPresetDoesNotReplaceCustomSettings() {
        val custom = PickerStyle(
            layout = PickerLayout.CARDS, capabilities = PickerCapabilities.HIDDEN,
            compact = true, showLogo = true, showProviderBar = false,
        )
        val picker = ModelPickerAppearance(PickerPreset.CUSTOM, custom)
        val material = picker.copy(preset = PickerPreset.MATERIAL)
        assertEquals(PickerLayout.CARDS, material.resolve().layout)
        assertEquals(PickerCapabilities.FULL, material.resolve().capabilities)
        val json = JsonInstant.encodeToString(DisplaySetting(modelPicker = material.copy(preset = PickerPreset.MINIMAL)))
        val restored = JsonInstant.decodeFromString<DisplaySetting>(json).modelPicker
        assertEquals(PickerLayout.PLAIN, restored.resolve().layout)
        assertFalse(restored.resolve().showLogo)
        assertEquals(custom, restored.copy(preset = PickerPreset.CUSTOM).resolve())
    }
}
