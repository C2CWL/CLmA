package com.clma.app.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.theme.PresetTheme

val AutumnThemePreset by lazy {
    PresetTheme(
        id = "autumn",
        name = {
            Text(stringResource(R.string.theme_name_autumn))
        },
        standardLight = lightPresetScheme(lightColors),
        standardDark = darkPresetScheme(darkColors),
    )
}

private val lightColors = longArrayOf(
    0xFF735C0C, 0xFFFFFFFF, 0xFFFFE08B, 0xFF584400, 0xFF695D3F,
    0xFFFFFFFF, 0xFFF2E1BB, 0xFF50462A, 0xFF47664A, 0xFFFFFFFF,
    0xFFC8ECC9, 0xFF2F4D34, 0xFFBA1A1A, 0xFFFFFFFF, 0xFFFFDAD6,
    0xFF93000A, 0xFFFFF8F1, 0xFF1F1B13, 0xFFFFF8F1, 0xFF1F1B13,
    0xFFEBE1CF, 0xFF4C4639, 0xFF7E7667, 0xFFCFC6B4, 0xFF000000,
    0xFF343027, 0xFFF8F0E2, 0xFFE3C46D, 0xFFE1D9CC, 0xFFFFF8F1,
    0xFFFFFFFF, 0xFFFBF3E5, 0xFFF5EDDF, 0xFFF0E7D9, 0xFFEAE1D4,
)

private val darkColors = longArrayOf(
    0xFFE3C46D, 0xFF3D2F00, 0xFF584400, 0xFFFFE08B, 0xFFD5C5A1,
    0xFF392F15, 0xFF50462A, 0xFFF2E1BB, 0xFFADCFAE, 0xFF19361F,
    0xFF2F4D34, 0xFFC8ECC9, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
    0xFFFFDAD6, 0xFF16130B, 0xFFEAE1D4, 0xFF16130B, 0xFFEAE1D4,
    0xFF4C4639, 0xFFCFC6B4, 0xFF989080, 0xFF4C4639, 0xFF000000,
    0xFFEAE1D4, 0xFF343027, 0xFF735C0C, 0xFF16130B, 0xFF3D392F,
    0xFF110E07, 0xFF1F1B13, 0xFF231F17, 0xFF2D2A21, 0xFF38342B,
)
