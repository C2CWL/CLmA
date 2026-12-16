package com.clma.app.ui.theme.presets

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Builds a preset colour scheme from 35 ARGB values given in a fixed order:
 * primary, onPrimary, primaryContainer, onPrimaryContainer, secondary, onSecondary, secondaryContainer, onSecondaryContainer, tertiary, onTertiary, tertiaryContainer, onTertiaryContainer, error, onError, errorContainer, onErrorContainer, background, onBackground, surface, onSurface, surfaceVariant, onSurfaceVariant, outline, outlineVariant, scrim, inverseSurface, inverseOnSurface, inversePrimary, surfaceDim, surfaceBright, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest.
 *
 * Roles that are not part of this list keep the Material 3 defaults.
 */
private fun schemeFrom(dark: Boolean, argb: LongArray): ColorScheme {
    require(argb.size == 35) { "a preset scheme needs 35 colours, got " + argb.size }
    val c = Array(argb.size) { Color(argb[it].toInt()) }
    return if (dark) {
        darkColorScheme(
            primary = c[0],
            onPrimary = c[1],
            primaryContainer = c[2],
            onPrimaryContainer = c[3],
            secondary = c[4],
            onSecondary = c[5],
            secondaryContainer = c[6],
            onSecondaryContainer = c[7],
            tertiary = c[8],
            onTertiary = c[9],
            tertiaryContainer = c[10],
            onTertiaryContainer = c[11],
            error = c[12],
            onError = c[13],
            errorContainer = c[14],
            onErrorContainer = c[15],
            background = c[16],
            onBackground = c[17],
            surface = c[18],
            onSurface = c[19],
            surfaceVariant = c[20],
            onSurfaceVariant = c[21],
            outline = c[22],
            outlineVariant = c[23],
            scrim = c[24],
            inverseSurface = c[25],
            inverseOnSurface = c[26],
            inversePrimary = c[27],
            surfaceDim = c[28],
            surfaceBright = c[29],
            surfaceContainerLowest = c[30],
            surfaceContainerLow = c[31],
            surfaceContainer = c[32],
            surfaceContainerHigh = c[33],
            surfaceContainerHighest = c[34]
        )
    } else {
        lightColorScheme(
            primary = c[0],
            onPrimary = c[1],
            primaryContainer = c[2],
            onPrimaryContainer = c[3],
            secondary = c[4],
            onSecondary = c[5],
            secondaryContainer = c[6],
            onSecondaryContainer = c[7],
            tertiary = c[8],
            onTertiary = c[9],
            tertiaryContainer = c[10],
            onTertiaryContainer = c[11],
            error = c[12],
            onError = c[13],
            errorContainer = c[14],
            onErrorContainer = c[15],
            background = c[16],
            onBackground = c[17],
            surface = c[18],
            onSurface = c[19],
            surfaceVariant = c[20],
            onSurfaceVariant = c[21],
            outline = c[22],
            outlineVariant = c[23],
            scrim = c[24],
            inverseSurface = c[25],
            inverseOnSurface = c[26],
            inversePrimary = c[27],
            surfaceDim = c[28],
            surfaceBright = c[29],
            surfaceContainerLowest = c[30],
            surfaceContainerLow = c[31],
            surfaceContainer = c[32],
            surfaceContainerHigh = c[33],
            surfaceContainerHighest = c[34]
        )
    }
}

internal fun lightPresetScheme(argb: LongArray): ColorScheme = schemeFrom(dark = false, argb = argb)

internal fun darkPresetScheme(argb: LongArray): ColorScheme = schemeFrom(dark = true, argb = argb)
