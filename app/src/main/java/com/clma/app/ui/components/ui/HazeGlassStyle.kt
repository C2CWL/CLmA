package com.clma.app.ui.components.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeSourceSelection
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassDefaults
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.SurfaceProfile
import dev.chrisbanes.haze.glass.material3.Material3
import dev.chrisbanes.haze.glass.hazeGlass
import com.clma.app.ui.pages.chat.chatChromeUsesSource
import com.clma.app.ui.theme.LocalDarkMode
import kotlin.math.sqrt

/**
 * Liquid glass recipe for floating surfaces (chat input bar and top-bar glass buttons).
 *
 * Characteristics:
 * 1. Translucent container tint so the backdrop is refracted rather than veiled in grey.
 * 2. Optical refraction with [SurfaceProfile.Squircle] and [RefractionProfile.Surface], creating
 *    a curved liquid dome that bends text and content passing underneath.
 * 3. Subtle chromatic dispersion and crisp specular highlights for a fluid, refractive glass feel.
 * 4. Light/dark response follows the app theme ([LocalDarkMode]), not the system night mode.
 */
@Composable
fun rikkaGlassStyle(
    containerShape: RoundedCornerShape,
    blurRadius: Dp = 20.dp,
    depth: Float = 0.5f,
    // Strength of the whole material, 1 = the recipe above, 0 = nothing but the backdrop.
    //
    // It used to scale the tint alone, which is why the clean layout's opacity slider looked
    // dead: at 0% the tint went away but a 12dp blur, its refraction and its specular rim stayed,
    // so the panel still read as a frosted slab. Everything that draws now scales with it.
    // Every other caller passes the default and is unchanged.
    tintStrength: Float = 1f,
    opticalStrength: Float = tintStrength,
): GlassStyle {
    val base = MaterialTheme.colorScheme.surfaceContainer
    val appearance = glassAppearance(darkTheme = LocalDarkMode.current)
    val strength = tintStrength.coerceIn(0f, 1f)
    val opticsStrength = opticalStrength.coerceIn(0f, 1f)
    return GlassStyle.Material3(
        containerColor = base.copy(alpha = 0.26f * strength),
        tint = base.copy(alpha = 0.16f * strength),
    ) {
        optics(
            GlassDefaults.optics.copy(
                // Blur, refraction and dispersion are part of the material's opacity: leaving them
                // at full size is what made a 0% panel still look frosted.
                blurRadius = OpticalSizeValue.Fixed(blurRadius * opticsStrength),
                depth = OpticalSizeValue.Fixed(depth),
                refractionStrength = 0.65f * opticsStrength,
                refractionHeightFraction = 0.22f,
                refractionDisplacement = 18.dp * opticsStrength,
                refractionDetailIntensity = 0.60f * opticsStrength,
                refractionFoldStrength = 0f,
                refractionProfile = RefractionProfile.Surface,
            )
        )
        surfaceProfile(SurfaceProfile.Squircle)
        specularIntensity(0.48f * opticsStrength)
        specularExponent(32f)
        chromaticAberrationStrength(0.16f * opticsStrength)
        edgeShadow(Color.Black.copy(alpha = 0.08f * opticsStrength))
        // Haze starts every glass style from its built-in light or dark response, picked from the
        // *system* night mode (LocalConfiguration.uiMode). Overwrite those values from the app theme,
        // otherwise a light app on a dark phone gets greyed-out glass (and the reverse).
        ambientResponse(appearance.ambientResponse)
        contrast(appearance.contrast)
        whitePoint(appearance.whitePoint)
        chromaMultiplier(appearance.chromaMultiplier)
        shape(containerShape)
    }
}

/** The theme-dependent part of Haze's built-in glass response. */
internal data class GlassAppearance(
    val ambientResponse: Float,
    val contrast: Float,
    val whitePoint: Float,
    val chromaMultiplier: Float,
)

/**
 * Haze 2.0.1's own light (`GlassDefaults`) and dark (`GlassStyle.regularDark`) values, chosen by
 * the app theme instead of the system night mode.
 */
internal fun glassAppearance(darkTheme: Boolean): GlassAppearance = if (darkTheme) {
    GlassAppearance(ambientResponse = 0.08f, contrast = 0.08f, whitePoint = -0.22f, chromaMultiplier = 1.1f)
} else {
    GlassAppearance(ambientResponse = 0.15f, contrast = 0f, whitePoint = 0.55f, chromaMultiplier = 1.5f)
}

/** Keep the default translucent, but hold more blur/refraction at mid-range opacity. */
internal fun chatGlassOpticalStrength(opacity: Float): Float = sqrt(opacity.coerceIn(0f, 1f))

internal const val CHAT_GLASS_BLUR_DP = 24

private val ChatContentSelection = HazeSourceSelection.All.where {
    chatChromeUsesSource(it.key)
}

/** Refract the scrolling messages over the wallpaper, not either layer in isolation. */
@Composable
internal fun Modifier.chatChromeGlass(
    hazeState: HazeState,
    shape: RoundedCornerShape,
    opacity: Float,
): Modifier {
    if (cleanPanelAlpha(opacity) == 0f) return this
    // 省电模式：不做液态玻璃折射/模糊，退回一块半透明纯色底板（文字照样看得清）。
    if (com.clma.app.powersave.LocalPowerSaving.current) {
        return this.background(
            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f + 0.4f * opacity.coerceIn(0f, 1f)),
        )
    }
    return hazeGlass(
        input = HazeInput.Sources(
            hazeState,
            selection = ChatContentSelection,
        ),
        performanceMode = HazePerformanceMode.Balanced,
        style = rikkaGlassStyle(
            shape,
            blurRadius = CHAT_GLASS_BLUR_DP.dp,
            depth = 0.4f,
            tintStrength = opacity,
            opticalStrength = chatGlassOpticalStrength(opacity),
        ),
    )
}
