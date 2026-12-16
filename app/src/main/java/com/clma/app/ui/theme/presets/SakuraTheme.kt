package com.clma.app.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.theme.PresetTheme

val SakuraThemePreset by lazy {
    PresetTheme(
        id = "sakura",
        name = {
            Text(stringResource(id = R.string.theme_name_sakura))
        },
        standardLight = lightPresetScheme(lightColors),
        standardDark = darkPresetScheme(darkColors),
    )
}

private val lightColors = longArrayOf(
    0xFF8E4955, 0xFFFFFFFF, 0xFFFFD9DD, 0xFF72333E, 0xFF76565A,
    0xFFFFFFFF, 0xFFFFD9DD, 0xFF5C3F43, 0xFF785831, 0xFFFFFFFF,
    0xFFFFDDB8, 0xFF5E411C, 0xFFBA1A1A, 0xFFFFFFFF, 0xFFFFDAD6,
    0xFF93000A, 0xFFFFF8F7, 0xFF22191A, 0xFFFFF8F7, 0xFF22191A,
    0xFFF3DDDF, 0xFF524345, 0xFF847374, 0xFFD7C1C3, 0xFF000000,
    0xFF382E2F, 0xFFFEEDED, 0xFFFFB2BC, 0xFFE7D6D7, 0xFFFFF8F7,
    0xFFFFFFFF, 0xFFFFF0F1, 0xFFFBEAEB, 0xFFF6E4E5, 0xFFF0DEDF,
)

private val darkColors = longArrayOf(
    0xFFFFB2BC, 0xFF561D28, 0xFF72333E, 0xFFFFD9DD, 0xFFE5BDC1,
    0xFF43292D, 0xFF5C3F43, 0xFFFFD9DD, 0xFFEABF8F, 0xFF452B07,
    0xFF5E411C, 0xFFFFDDB8, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
    0xFFFFDAD6, 0xFF1A1112, 0xFFF0DEDF, 0xFF1A1112, 0xFFF0DEDF,
    0xFF524345, 0xFFD7C1C3, 0xFF9F8C8E, 0xFF524345, 0xFF000000,
    0xFFF0DEDF, 0xFF382E2F, 0xFF8E4955, 0xFF1A1112, 0xFF413738,
    0xFF140C0D, 0xFF22191A, 0xFF261D1E, 0xFF312828, 0xFF3D3233,
)
