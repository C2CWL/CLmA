package com.clma.app.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.theme.PresetTheme

/**
 * Gemini 冷调：冷白底（#F8FAFD）、近黑深色底（#131314），Google 蓝作强调色（浅色 #1A73E8、深色 #A8C7FA），
 * 冷灰文字。取自 Gemini 界面观感的近似配色，并非官方色板。
 */
val GeminiThemePreset by lazy {
    PresetTheme(
        id = "gemini",
        name = {
            Text(stringResource(id = R.string.theme_name_gemini))
        },
        standardLight = lightPresetScheme(lightColors),
        standardDark = darkPresetScheme(darkColors),
    )
}

private val lightColors = longArrayOf(
    0xFF1A73E8, 0xFFFFFFFF, 0xFFD3E3FD, 0xFF041E49, 0xFF5F6368,
    0xFFFFFFFF, 0xFFE8EEF6, 0xFF1F1F1F, 0xFF146C2E, 0xFFFFFFFF,
    0xFFC4EED0, 0xFF072711, 0xFFB3261E, 0xFFFFFFFF, 0xFFF9DEDC,
    0xFF601410, 0xFFF8FAFD, 0xFF1F1F1F, 0xFFF8FAFD, 0xFF1F1F1F,
    0xFFE8EEF6, 0xFF5F6368, 0xFF9AA0A6, 0xFFDADCE0, 0xFF000000,
    0xFF303030, 0xFFF2F2F2, 0xFFA8C7FA, 0xFFDDE3EA, 0xFFFFFFFF,
    0xFFFFFFFF, 0xFFF4F7FB, 0xFFF0F4F9, 0xFFE8EEF6, 0xFFE1E7EF,
)

private val darkColors = longArrayOf(
    0xFFA8C7FA, 0xFF062E6F, 0xFF0842A0, 0xFFD3E3FD, 0xFFC4C7C5,
    0xFF2D312F, 0xFF282A2C, 0xFFE3E3E3, 0xFF6DD58C, 0xFF0A3818,
    0xFF0F5223, 0xFFC4EED0, 0xFFF2B8B5, 0xFF601410, 0xFF8C1D18,
    0xFFF9DEDC, 0xFF131314, 0xFFE3E3E3, 0xFF131314, 0xFFE3E3E3,
    0xFF282A2C, 0xFFC4C7C5, 0xFF8E918F, 0xFF3C4043, 0xFF000000,
    0xFFE3E3E3, 0xFF303030, 0xFF1A73E8, 0xFF131314, 0xFF37393B,
    0xFF0E0E0F, 0xFF1B1B1C, 0xFF1E1F20, 0xFF282A2C, 0xFF333537,
)
