package com.clma.app.ui.theme

import androidx.compose.material3.ColorScheme
import com.clma.material3.toColorScheme
import dynamiccolor.ColorSpecs
import dynamiccolor.DynamicScheme
import dynamiccolor.Variant
import hct.Hct
import kotlinx.serialization.Serializable
import palettes.TonalPalette
import kotlin.uuid.Uuid

/**
 * A theme created by the user from one to three colours. Stored in settings, so the serialized
 * field names and defaults must not change.
 *
 * The colour scheme is generated with Material You "tonal spot" at the default spec, platform and
 * contrast. When the user picks a secondary or tertiary colour, that colour's tonal palette
 * replaces the generated one.
 */
@Serializable
data class CustomTheme(
    val id: String = Uuid.random().toString(),
    val name: String = "",
    val primaryColorArgb: Long = 0xFF6750A4,
    val secondaryColorArgb: Long? = null,
    val tertiaryColorArgb: Long? = null,
) {
    fun generateColorScheme(dark: Boolean): ColorScheme {
        val seed = Hct.fromInt(primaryColorArgb.toInt())
        val variant = Variant.TONAL_SPOT
        val specVersion = DynamicScheme.DEFAULT_SPEC_VERSION
        val platform = DynamicScheme.DEFAULT_PLATFORM
        val contrast = 0.0
        val spec = ColorSpecs.get(specVersion)

        val secondary = secondaryColorArgb
            ?.let { TonalPalette.fromInt(it.toInt()) }
            ?: spec.getSecondaryPalette(variant, seed, dark, platform, contrast)
        val tertiary = tertiaryColorArgb
            ?.let { TonalPalette.fromInt(it.toInt()) }
            ?: spec.getTertiaryPalette(variant, seed, dark, platform, contrast)

        return DynamicScheme(
            seed,
            variant,
            dark,
            contrast,
            platform,
            specVersion,
            spec.getPrimaryPalette(variant, seed, dark, platform, contrast),
            secondary,
            tertiary,
            spec.getNeutralPalette(variant, seed, dark, platform, contrast),
            spec.getNeutralVariantPalette(variant, seed, dark, platform, contrast),
            spec.getErrorPalette(variant, seed, dark, platform, contrast),
        ).toColorScheme()
    }
}
