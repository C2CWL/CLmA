package com.clma.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Snapshot of every preset theme, taken from the previous implementation before the
 * upstream rewrite: ids and order of the selectable presets, and all 35 colour roles of the
 * light and dark scheme of each preset (ARGB hex). Any visible colour change fails here.
 */
class PresetThemeSnapshotTest {
    private fun roles(s: ColorScheme): List<Pair<String, Color>> = listOf(
        "primary" to s.primary,
        "onPrimary" to s.onPrimary,
        "primaryContainer" to s.primaryContainer,
        "onPrimaryContainer" to s.onPrimaryContainer,
        "secondary" to s.secondary,
        "onSecondary" to s.onSecondary,
        "secondaryContainer" to s.secondaryContainer,
        "onSecondaryContainer" to s.onSecondaryContainer,
        "tertiary" to s.tertiary,
        "onTertiary" to s.onTertiary,
        "tertiaryContainer" to s.tertiaryContainer,
        "onTertiaryContainer" to s.onTertiaryContainer,
        "error" to s.error,
        "onError" to s.onError,
        "errorContainer" to s.errorContainer,
        "onErrorContainer" to s.onErrorContainer,
        "background" to s.background,
        "onBackground" to s.onBackground,
        "surface" to s.surface,
        "onSurface" to s.onSurface,
        "surfaceVariant" to s.surfaceVariant,
        "onSurfaceVariant" to s.onSurfaceVariant,
        "outline" to s.outline,
        "outlineVariant" to s.outlineVariant,
        "scrim" to s.scrim,
        "inverseSurface" to s.inverseSurface,
        "inverseOnSurface" to s.inverseOnSurface,
        "inversePrimary" to s.inversePrimary,
        "surfaceDim" to s.surfaceDim,
        "surfaceBright" to s.surfaceBright,
        "surfaceContainerLowest" to s.surfaceContainerLowest,
        "surfaceContainerLow" to s.surfaceContainerLow,
        "surfaceContainer" to s.surfaceContainer,
        "surfaceContainerHigh" to s.surfaceContainerHigh,
        "surfaceContainerHighest" to s.surfaceContainerHighest,
    )

    private fun check(scheme: ColorScheme, expected: List<Long>) {
        val actual = roles(scheme)
        assertEquals(expected.size, actual.size)
        actual.forEachIndexed { i, (name, color) ->
            assertEquals(name, expected[i], color.toArgb().toLong() and 0xFFFFFFFFL)
        }
    }

    @Test
    fun presetIdsAndOrderAreUnchanged() {
        assertEquals(listOf("sakura", "ocean", "spring", "autumn", "black", "minimal", "claude", "gemini"), PresetThemes.map { it.id })
    }

    @Test
    fun unknownIdFallsBackToSakura() {
        assertEquals("sakura", findPresetTheme("does-not-exist").id)
        assertEquals("ocean", findPresetTheme("ocean").id)
    }

    @Test
    fun sakuraLightColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "sakura" }
        check(preset.standardLight, listOf(
            0xFF8E4955, 0xFFFFFFFF, 0xFFFFD9DD, 0xFF72333E, 0xFF76565A,
            0xFFFFFFFF, 0xFFFFD9DD, 0xFF5C3F43, 0xFF785831, 0xFFFFFFFF,
            0xFFFFDDB8, 0xFF5E411C, 0xFFBA1A1A, 0xFFFFFFFF, 0xFFFFDAD6,
            0xFF93000A, 0xFFFFF8F7, 0xFF22191A, 0xFFFFF8F7, 0xFF22191A,
            0xFFF3DDDF, 0xFF524345, 0xFF847374, 0xFFD7C1C3, 0xFF000000,
            0xFF382E2F, 0xFFFEEDED, 0xFFFFB2BC, 0xFFE7D6D7, 0xFFFFF8F7,
            0xFFFFFFFF, 0xFFFFF0F1, 0xFFFBEAEB, 0xFFF6E4E5, 0xFFF0DEDF,
        ))
    }

    @Test
    fun sakuraDarkColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "sakura" }
        check(preset.standardDark, listOf(
            0xFFFFB2BC, 0xFF561D28, 0xFF72333E, 0xFFFFD9DD, 0xFFE5BDC1,
            0xFF43292D, 0xFF5C3F43, 0xFFFFD9DD, 0xFFEABF8F, 0xFF452B07,
            0xFF5E411C, 0xFFFFDDB8, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
            0xFFFFDAD6, 0xFF1A1112, 0xFFF0DEDF, 0xFF1A1112, 0xFFF0DEDF,
            0xFF524345, 0xFFD7C1C3, 0xFF9F8C8E, 0xFF524345, 0xFF000000,
            0xFFF0DEDF, 0xFF382E2F, 0xFF8E4955, 0xFF1A1112, 0xFF413738,
            0xFF140C0D, 0xFF22191A, 0xFF261D1E, 0xFF312828, 0xFF3D3233,
        ))
    }

    @Test
    fun oceanLightColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "ocean" }
        check(preset.standardLight, listOf(
            0xFF116682, 0xFFFFFFFF, 0xFFBDE9FF, 0xFF004D64, 0xFF4D616C,
            0xFFFFFFFF, 0xFFD0E6F2, 0xFF354A53, 0xFF5D5B7D, 0xFFFFFFFF,
            0xFFE3DFFF, 0xFF454364, 0xFFBA1A1A, 0xFFFFFFFF, 0xFFFFDAD6,
            0xFF93000A, 0xFFF6FAFD, 0xFF171C1F, 0xFFF6FAFD, 0xFF171C1F,
            0xFFDCE4E9, 0xFF40484C, 0xFF70787D, 0xFFC0C8CD, 0xFF000000,
            0xFF2C3134, 0xFFEDF1F5, 0xFF8BD0EF, 0xFFD6DBDE, 0xFFF6FAFD,
            0xFFFFFFFF, 0xFFF0F4F8, 0xFFEAEEF2, 0xFFE4E9EC, 0xFFDFE3E7,
        ))
    }

    @Test
    fun oceanDarkColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "ocean" }
        check(preset.standardDark, listOf(
            0xFF8BD0EF, 0xFF003546, 0xFF004D64, 0xFFBDE9FF, 0xFFB4CAD6,
            0xFF1F333C, 0xFF354A53, 0xFFD0E6F2, 0xFFC6C2EA, 0xFF2E2D4D,
            0xFF454364, 0xFFE3DFFF, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
            0xFFFFDAD6, 0xFF0F1417, 0xFFDFE3E7, 0xFF0F1417, 0xFFDFE3E7,
            0xFF40484C, 0xFFC0C8CD, 0xFF8A9297, 0xFF40484C, 0xFF000000,
            0xFFDFE3E7, 0xFF2C3134, 0xFF116682, 0xFF0F1417, 0xFF353A3D,
            0xFF0A0F11, 0xFF171C1F, 0xFF1B2023, 0xFF262B2D, 0xFF303538,
        ))
    }

    @Test
    fun springLightColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "spring" }
        check(preset.standardLight, listOf(
            0xFF4C662B, 0xFFFFFFFF, 0xFFCDEDA3, 0xFF354E16, 0xFF586249,
            0xFFFFFFFF, 0xFFDCE7C8, 0xFF404A33, 0xFF386663, 0xFFFFFFFF,
            0xFFBCECE7, 0xFF1F4E4B, 0xFFBA1A1A, 0xFFFFFFFF, 0xFFFFDAD6,
            0xFF93000A, 0xFFF9FAEF, 0xFF1A1C16, 0xFFF9FAEF, 0xFF1A1C16,
            0xFFE1E4D5, 0xFF44483D, 0xFF75796C, 0xFFC5C8BA, 0xFF000000,
            0xFF2F312A, 0xFFF1F2E6, 0xFFB1D18A, 0xFFDADBD0, 0xFFF9FAEF,
            0xFFFFFFFF, 0xFFF3F4E9, 0xFFEEEFE3, 0xFFE8E9DE, 0xFFE2E3D8,
        ))
    }

    @Test
    fun springDarkColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "spring" }
        check(preset.standardDark, listOf(
            0xFFB1D18A, 0xFF1F3701, 0xFF354E16, 0xFFCDEDA3, 0xFFBFCBAD,
            0xFF2A331E, 0xFF404A33, 0xFFDCE7C8, 0xFFA0D0CB, 0xFF003735,
            0xFF1F4E4B, 0xFFBCECE7, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
            0xFFFFDAD6, 0xFF12140E, 0xFFE2E3D8, 0xFF12140E, 0xFFE2E3D8,
            0xFF44483D, 0xFFC5C8BA, 0xFF8F9285, 0xFF44483D, 0xFF000000,
            0xFFE2E3D8, 0xFF2F312A, 0xFF4C662B, 0xFF12140E, 0xFF383A32,
            0xFF0C0F09, 0xFF1A1C16, 0xFF1E201A, 0xFF282B24, 0xFF33362E,
        ))
    }

    @Test
    fun autumnLightColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "autumn" }
        check(preset.standardLight, listOf(
            0xFF735C0C, 0xFFFFFFFF, 0xFFFFE08B, 0xFF584400, 0xFF695D3F,
            0xFFFFFFFF, 0xFFF2E1BB, 0xFF50462A, 0xFF47664A, 0xFFFFFFFF,
            0xFFC8ECC9, 0xFF2F4D34, 0xFFBA1A1A, 0xFFFFFFFF, 0xFFFFDAD6,
            0xFF93000A, 0xFFFFF8F1, 0xFF1F1B13, 0xFFFFF8F1, 0xFF1F1B13,
            0xFFEBE1CF, 0xFF4C4639, 0xFF7E7667, 0xFFCFC6B4, 0xFF000000,
            0xFF343027, 0xFFF8F0E2, 0xFFE3C46D, 0xFFE1D9CC, 0xFFFFF8F1,
            0xFFFFFFFF, 0xFFFBF3E5, 0xFFF5EDDF, 0xFFF0E7D9, 0xFFEAE1D4,
        ))
    }

    @Test
    fun autumnDarkColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "autumn" }
        check(preset.standardDark, listOf(
            0xFFE3C46D, 0xFF3D2F00, 0xFF584400, 0xFFFFE08B, 0xFFD5C5A1,
            0xFF392F15, 0xFF50462A, 0xFFF2E1BB, 0xFFADCFAE, 0xFF19361F,
            0xFF2F4D34, 0xFFC8ECC9, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
            0xFFFFDAD6, 0xFF16130B, 0xFFEAE1D4, 0xFF16130B, 0xFFEAE1D4,
            0xFF4C4639, 0xFFCFC6B4, 0xFF989080, 0xFF4C4639, 0xFF000000,
            0xFFEAE1D4, 0xFF343027, 0xFF735C0C, 0xFF16130B, 0xFF3D392F,
            0xFF110E07, 0xFF1F1B13, 0xFF231F17, 0xFF2D2A21, 0xFF38342B,
        ))
    }

    @Test
    fun blackLightColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "black" }
        check(preset.standardLight, listOf(
            0xFF606060, 0xFFFFFCFC, 0xFFE6E6E6, 0xFF424242, 0xFF424242,
            0xFF6E6E6E, 0xFFF3F3F3, 0xFF575757, 0xFF343434, 0xFFFCFCFC,
            0xFF444444, 0xFFB5B5B5, 0xFFDC2626, 0xFFFCFCFC, 0xFFFEE2E2,
            0xFF991B1B, 0xFFFFFFFF, 0xFF252525, 0xFFFFFFFF, 0xFF252525,
            0xFFF7F7F7, 0xFF444444, 0xFFB5B5B5, 0xFFEBEBEB, 0xFF000000,
            0xFF343434, 0xFFEEEEF0, 0xFFEBEBEB, 0xFFF7F7F7, 0xFFFFFFFF,
            0xFFFFFFFF, 0xFFF8F8F8, 0xFFF7F7F7, 0xFFEBEBEB, 0xFFE8E8E8,
        ))
    }

    @Test
    fun blackDarkColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "black" }
        check(preset.standardDark, listOf(
            0xFFEBEBEB, 0xFF343434, 0xFF3B3B3B, 0xFFB5B5B5, 0xFFB5B5B5,
            0xFF343434, 0xFF444444, 0xFFFCFCFC, 0xFFEBEBEB, 0xFF343434,
            0xFF444444, 0xFFB5B5B5, 0xFFEF4444, 0xFF7F1D1D, 0xFF991B1B,
            0xFFFEE2E2, 0xFF1C1C1C, 0xFFFCFCFC, 0xFF1C1C1C, 0xFFFCFCFC,
            0xFF444444, 0xFFB5B5B5, 0xFF8E8E8E, 0xFF444444, 0xFF000000,
            0xFFFCFCFC, 0xFF343434, 0xFF8E8E8E, 0xFF252525, 0xFF444444,
            0xFF1A1A1A, 0xFF252525, 0xFF2A2A2A, 0xFF343434, 0xFF3F3F3F,
        ))
    }

    @Test
    fun minimalLightColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "minimal" }
        check(preset.standardLight, listOf(
            0xFF2563EB, 0xFFFFFFFF, 0xFFE7F0FE, 0xFF1B4ACB, 0xFF565A61,
            0xFFFFFFFF, 0xFFEFF0F2, 0xFF3B3E44, 0xFF8A6A16, 0xFFFFFFFF,
            0xFFFCEFCE, 0xFF6A5008, 0xFFD93A32, 0xFFFFFFFF, 0xFFFDE7E5,
            0xFFA31710, 0xFFFFFFFF, 0xFF16181D, 0xFFFFFFFF, 0xFF16181D,
            0xFFF1F2F4, 0xFF6A6E75, 0xFFC7CACF, 0xFFE8E9EC, 0xFF000000,
            0xFF2A2C31, 0xFFF3F4F6, 0xFFAAC7FF, 0xFFECEDEF, 0xFFFFFFFF,
            0xFFFFFFFF, 0xFFFAFAFB, 0xFFF6F7F8, 0xFFF1F2F4, 0xFFEAEBEE,
        ))
    }

    @Test
    fun minimalDarkColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "minimal" }
        check(preset.standardDark, listOf(
            0xFF8CB0FF, 0xFF082C6E, 0xFF1D3E7F, 0xFFD9E4FF, 0xFFC3C6CC,
            0xFF2B2E33, 0xFF3A3D43, 0xFFE2E4E8, 0xFFE8CB84, 0xFF3F2E00,
            0xFF5B4400, 0xFFFFE6AA, 0xFFFFB4AB, 0xFF690005, 0xFF93000A,
            0xFFFFDAD6, 0xFF0F1012, 0xFFE6E7EA, 0xFF0F1012, 0xFFE6E7EA,
            0xFF2B2D31, 0xFFA0A4AB, 0xFF4C4F55, 0xFF2E3035, 0xFF000000,
            0xFFE6E7EA, 0xFF2A2C31, 0xFF2563EB, 0xFF0F1012, 0xFF35373C,
            0xFF0A0B0C, 0xFF151619, 0xFF1A1B1E, 0xFF222327, 0xFF2A2C30,
        ))
    }

    @Test
    fun claudeLightColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "claude" }
        check(preset.standardLight, listOf(
            0xFFBC5A38, 0xFFFFFFFF, 0xFFF5E2D6, 0xFF7A3420, 0xFF7A7066,
            0xFFFFFFFF, 0xFFECE7DF, 0xFF2E2A26, 0xFF9A6C3E, 0xFFFFFFFF,
            0xFFEFE0C8, 0xFF4F3A1E, 0xFFB3261E, 0xFFFFFFFF, 0xFFF9DEDC,
            0xFF601410, 0xFFFAF8F5, 0xFF2E2A26, 0xFFFAF8F5, 0xFF2E2A26,
            0xFFECE7DF, 0xFF6F665C, 0xFFA89E92, 0xFFD6CEC2, 0xFF000000,
            0xFF34302C, 0xFFF5F1EB, 0xFFF0A88C, 0xFFE6E1D8, 0xFFFFFFFF,
            0xFFFFFFFF, 0xFFF6F3EE, 0xFFF2EFE9, 0xFFECE7DF, 0xFFE6E1D8,
        ))
    }

    @Test
    fun claudeDarkColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "claude" }
        check(preset.standardDark, listOf(
            0xFFE08A6D, 0xFF3A170A, 0xFF7A3A24, 0xFFFFDBCD, 0xFFC9C0B4,
            0xFF36312B, 0xFF3A3631, 0xFFECE7DF, 0xFFE0BE8C, 0xFF422C0C,
            0xFF5C4525, 0xFFFFDDB0, 0xFFF2B8B5, 0xFF601410, 0xFF8C1D18,
            0xFFF9DEDC, 0xFF1F1E1D, 0xFFECE8E1, 0xFF1F1E1D, 0xFFECE8E1,
            0xFF3A3631, 0xFFB8AFA4, 0xFF8A8279, 0xFF45413B, 0xFF000000,
            0xFFECE8E1, 0xFF34302C, 0xFFBC5A38, 0xFF1F1E1D, 0xFF44423E,
            0xFF171614, 0xFF242321, 0xFF2A2927, 0xFF33312E, 0xFF3D3A36,
        ))
    }

    @Test
    fun geminiLightColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "gemini" }
        check(preset.standardLight, listOf(
            0xFF1A73E8, 0xFFFFFFFF, 0xFFD3E3FD, 0xFF041E49, 0xFF5F6368,
            0xFFFFFFFF, 0xFFE8EEF6, 0xFF1F1F1F, 0xFF146C2E, 0xFFFFFFFF,
            0xFFC4EED0, 0xFF072711, 0xFFB3261E, 0xFFFFFFFF, 0xFFF9DEDC,
            0xFF601410, 0xFFF8FAFD, 0xFF1F1F1F, 0xFFF8FAFD, 0xFF1F1F1F,
            0xFFE8EEF6, 0xFF5F6368, 0xFF9AA0A6, 0xFFDADCE0, 0xFF000000,
            0xFF303030, 0xFFF2F2F2, 0xFFA8C7FA, 0xFFDDE3EA, 0xFFFFFFFF,
            0xFFFFFFFF, 0xFFF4F7FB, 0xFFF0F4F9, 0xFFE8EEF6, 0xFFE1E7EF,
        ))
    }

    @Test
    fun geminiDarkColorsAreUnchanged() {
        val preset = PresetThemes.single { it.id == "gemini" }
        check(preset.standardDark, listOf(
            0xFFA8C7FA, 0xFF062E6F, 0xFF0842A0, 0xFFD3E3FD, 0xFFC4C7C5,
            0xFF2D312F, 0xFF282A2C, 0xFFE3E3E3, 0xFF6DD58C, 0xFF0A3818,
            0xFF0F5223, 0xFFC4EED0, 0xFFF2B8B5, 0xFF601410, 0xFF8C1D18,
            0xFFF9DEDC, 0xFF131314, 0xFFE3E3E3, 0xFF131314, 0xFFE3E3E3,
            0xFF282A2C, 0xFFC4C7C5, 0xFF8E918F, 0xFF3C4043, 0xFF000000,
            0xFFE3E3E3, 0xFF303030, 0xFF1A73E8, 0xFF131314, 0xFF37393B,
            0xFF0E0E0F, 0xFF1B1B1C, 0xFF1E1F20, 0xFF282A2C, 0xFF333537,
        ))
    }

}
