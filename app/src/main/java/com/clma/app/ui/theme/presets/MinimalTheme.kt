package com.clma.app.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.theme.PresetTheme

/**
 * 极简中性风格：纯白/近黑底色，中性灰的表面层级，细淡边框，
 * 低饱和蓝作为强调色，少量琥珀作为点缀色。
 */
val MinimalThemePreset by lazy {
    PresetTheme(
        id = "minimal",
        name = {
            Text(stringResource(id = R.string.theme_name_minimal))
        },
        standardLight = lightPresetScheme(lightColors),
        standardDark = darkPresetScheme(darkColors),
    )
}

private val lightColors = longArrayOf(
    0xFF2563EB, 0xFFFFFFFF, 0xFFE7F0FE, 0xFF1B4ACB, 0xFF565A61,
    0xFFFFFFFF, 0xFFEFF0F2, 0xFF3B3E44, 0xFF8A6A16, 0xFFFFFFFF,
    0xFFFCEFCE, 0xFF6A5008, 0xFFD93A32, 0xFFFFFFFF, 0xFFFDE7E5,
    0xFFA31710, 0xFFFFFFFF, 0xFF16181D, 0xFFFFFFFF, 0xFF16181D,
    0xFFF1F2F4, 0xFF6A6E75, 0xFFC7CACF, 0xFFE8E9EC, 0xFF000000,
    0xFF2A2C31, 0xFFF3F4F6, 0xFFAAC7FF, 0xFFECEDEF, 0xFFFFFFFF,
    0xFFFFFFFF, 0xFFFAFAFB, 0xFFF6F7F8, 0xFFF1F2F4, 0xFFEAEBEE,
)

private val darkColors = longArrayOf(
    0xFF8CB0FF, 0xFF082C6E, 0xFF1D3E7F, 0xFFD9E4FF, 0xFFC3C6CC,
    0xFF2B2E33, 0xFF3A3D43, 0xFFE2E4E8, 0xFFE8CB84, 0xFF3F2E00,
    0xFF5B4400, 0xFFFFE6AA, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
    0xFFFFDAD6, 0xFF0F1012, 0xFFE6E7EA, 0xFF0F1012, 0xFFE6E7EA,
    0xFF2B2D31, 0xFFA0A4AB, 0xFF4C4F55, 0xFF2E3035, 0xFF000000,
    0xFFE6E7EA, 0xFF2A2C31, 0xFF2563EB, 0xFF0F1012, 0xFF35373C,
    0xFF0A0B0C, 0xFF151619, 0xFF1A1B1E, 0xFF222327, 0xFF2A2C30,
)
