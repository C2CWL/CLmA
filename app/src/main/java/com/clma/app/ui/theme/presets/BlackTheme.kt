package com.clma.app.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.theme.PresetTheme

val BlackThemePreset by lazy {
    PresetTheme(
        id = "black",
        name = {
            Text(stringResource(id = R.string.theme_name_black))
        },
        standardLight = lightPresetScheme(lightColors),
        standardDark = darkPresetScheme(darkColors),
    )
}

private val lightColors = longArrayOf(
    0xFF606060, 0xFFFFFCFC, 0xFFE6E6E6, 0xFF424242, 0xFF424242,
    0xFF6E6E6E, 0xFFF3F3F3, 0xFF575757, 0xFF343434, 0xFFFCFCFC,
    0xFF444444, 0xFFB5B5B5, 0xFFDC2626, 0xFFFCFCFC, 0xFFFEE2E2,
    0xFF991B1B, 0xFFFFFFFF, 0xFF252525, 0xFFFFFFFF, 0xFF252525,
    0xFFF7F7F7, 0xFF444444, 0xFFB5B5B5, 0xFFEBEBEB, 0xFF000000,
    0xFF343434, 0xFFEEEEF0, 0xFFEBEBEB, 0xFFF7F7F7, 0xFFFFFFFF,
    0xFFFFFFFF, 0xFFF8F8F8, 0xFFF7F7F7, 0xFFEBEBEB, 0xFFE8E8E8,
)

private val darkColors = longArrayOf(
    0xFFEBEBEB, 0xFF343434, 0xFF3B3B3B, 0xFFB5B5B5, 0xFFB5B5B5,
    0xFF343434, 0xFF444444, 0xFFFCFCFC, 0xFFEBEBEB, 0xFF343434,
    0xFF444444, 0xFFB5B5B5, 0xFFEF4444, 0xFF7F1D1D, 0xFF991B1B,
    0xFFFEE2E2, 0xFF1C1C1C, 0xFFFCFCFC, 0xFF1C1C1C, 0xFFFCFCFC,
    0xFF444444, 0xFFB5B5B5, 0xFF8E8E8E, 0xFF444444, 0xFF000000,
    0xFFFCFCFC, 0xFF343434, 0xFF8E8E8E, 0xFF252525, 0xFF444444,
    0xFF1A1A1A, 0xFF252525, 0xFF2A2A2A, 0xFF343434, 0xFF3F3F3F,
)
