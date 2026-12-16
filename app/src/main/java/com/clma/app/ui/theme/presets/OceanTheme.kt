package com.clma.app.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.theme.PresetTheme

val OceanThemePreset by lazy {
    PresetTheme(
        id = "ocean",
        name = {
            Text(stringResource(id = R.string.theme_name_ocean))
        },
        standardLight = lightPresetScheme(lightColors),
        standardDark = darkPresetScheme(darkColors),
    )
}

private val lightColors = longArrayOf(
    0xFF116682, 0xFFFFFFFF, 0xFFBDE9FF, 0xFF004D64, 0xFF4D616C,
    0xFFFFFFFF, 0xFFD0E6F2, 0xFF354A53, 0xFF5D5B7D, 0xFFFFFFFF,
    0xFFE3DFFF, 0xFF454364, 0xFFBA1A1A, 0xFFFFFFFF, 0xFFFFDAD6,
    0xFF93000A, 0xFFF6FAFD, 0xFF171C1F, 0xFFF6FAFD, 0xFF171C1F,
    0xFFDCE4E9, 0xFF40484C, 0xFF70787D, 0xFFC0C8CD, 0xFF000000,
    0xFF2C3134, 0xFFEDF1F5, 0xFF8BD0EF, 0xFFD6DBDE, 0xFFF6FAFD,
    0xFFFFFFFF, 0xFFF0F4F8, 0xFFEAEEF2, 0xFFE4E9EC, 0xFFDFE3E7,
)

private val darkColors = longArrayOf(
    0xFF8BD0EF, 0xFF003546, 0xFF004D64, 0xFFBDE9FF, 0xFFB4CAD6,
    0xFF1F333C, 0xFF354A53, 0xFFD0E6F2, 0xFFC6C2EA, 0xFF2E2D4D,
    0xFF454364, 0xFFE3DFFF, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
    0xFFFFDAD6, 0xFF0F1417, 0xFFDFE3E7, 0xFF0F1417, 0xFFDFE3E7,
    0xFF40484C, 0xFFC0C8CD, 0xFF8A9297, 0xFF40484C, 0xFF000000,
    0xFFDFE3E7, 0xFF2C3134, 0xFF116682, 0xFF0F1417, 0xFF353A3D,
    0xFF0A0F11, 0xFF171C1F, 0xFF1B2023, 0xFF262B2D, 0xFF303538,
)
