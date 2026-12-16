package com.clma.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.clma.app.ui.theme.presets.AutumnThemePreset
import com.clma.app.ui.theme.presets.BlackThemePreset
import com.clma.app.ui.theme.presets.ClaudeThemePreset
import com.clma.app.ui.theme.presets.GeminiThemePreset
import com.clma.app.ui.theme.presets.MinimalThemePreset
import com.clma.app.ui.theme.presets.OceanThemePreset
import com.clma.app.ui.theme.presets.SakuraThemePreset
import com.clma.app.ui.theme.presets.SpringThemePreset

/** A selectable built-in theme: a persisted [id], a display [name], and its light and dark schemes. */
data class PresetTheme(
    val id: String,
    val name: @Composable () -> Unit,
    val standardLight: ColorScheme,
    val standardDark: ColorScheme,
) {
    fun getColorScheme(dark: Boolean): ColorScheme = if (dark) standardDark else standardLight
}

/** Built-in themes in the order they are offered to the user. */
val PresetThemes: List<PresetTheme> by lazy {
    listOf(
        SakuraThemePreset,
        OceanThemePreset,
        SpringThemePreset,
        AutumnThemePreset,
        BlackThemePreset,
        MinimalThemePreset,
        ClaudeThemePreset,
        GeminiThemePreset,
    )
}

/** Built-in theme with this [id]; Sakura when no built-in theme has it. */
fun findPresetTheme(id: String): PresetTheme =
    PresetThemes.firstOrNull { it.id == id } ?: SakuraThemePreset

/**
 * Theme with this [id]: a built-in theme, otherwise a user-made theme wrapped as a preset,
 * otherwise null.
 */
fun findThemeById(id: String, customThemes: List<CustomTheme>): PresetTheme? {
    PresetThemes.firstOrNull { it.id == id }?.let { return it }
    val custom = customThemes.firstOrNull { it.id == id } ?: return null
    return PresetTheme(
        id = custom.id,
        name = { Text(custom.name) },
        standardLight = custom.generateColorScheme(dark = false),
        standardDark = custom.generateColorScheme(dark = true),
    )
}
