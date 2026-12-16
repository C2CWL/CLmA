package com.clma.app.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.theme.PresetTheme

val SpringThemePreset by lazy {
    PresetTheme(
        id = "spring",
        name = {
            Text(stringResource(id = R.string.theme_name_spring))
        },
        standardLight = lightPresetScheme(lightColors),
        standardDark = darkPresetScheme(darkColors),
    )
}

private val lightColors = longArrayOf(
    0xFF4C662B, 0xFFFFFFFF, 0xFFCDEDA3, 0xFF354E16, 0xFF586249,
    0xFFFFFFFF, 0xFFDCE7C8, 0xFF404A33, 0xFF386663, 0xFFFFFFFF,
    0xFFBCECE7, 0xFF1F4E4B, 0xFFBA1A1A, 0xFFFFFFFF, 0xFFFFDAD6,
    0xFF93000A, 0xFFF9FAEF, 0xFF1A1C16, 0xFFF9FAEF, 0xFF1A1C16,
    0xFFE1E4D5, 0xFF44483D, 0xFF75796C, 0xFFC5C8BA, 0xFF000000,
    0xFF2F312A, 0xFFF1F2E6, 0xFFB1D18A, 0xFFDADBD0, 0xFFF9FAEF,
    0xFFFFFFFF, 0xFFF3F4E9, 0xFFEEEFE3, 0xFFE8E9DE, 0xFFE2E3D8,
)

private val darkColors = longArrayOf(
    0xFFB1D18A, 0xFF1F3701, 0xFF354E16, 0xFFCDEDA3, 0xFFBFCBAD,
    0xFF2A331E, 0xFF404A33, 0xFFDCE7C8, 0xFFA0D0CB, 0xFF003735,
    0xFF1F4E4B, 0xFFBCECE7, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
    0xFFFFDAD6, 0xFF12140E, 0xFFE2E3D8, 0xFF12140E, 0xFFE2E3D8,
    0xFF44483D, 0xFFC5C8BA, 0xFF8F9285, 0xFF44483D, 0xFF000000,
    0xFFE2E3D8, 0xFF2F312A, 0xFF4C662B, 0xFF12140E, 0xFF383A32,
    0xFF0C0F09, 0xFF1A1C16, 0xFF1E201A, 0xFF282B24, 0xFF33362E,
)
