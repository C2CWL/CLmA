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

@Composable
fun rikkaGlassStyle(
    containerShape: RoundedCornerShape,
    blurRadius: Dp = 20.dp,
    depth: Float = 0.5f,
    tintStrength: Float = 1f,
    opticalStrength: Float = tintStrength,
): GlassStyle {
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val response = glassAppearance(LocalDarkMode.current)
    val tintScale = tintStrength.coerceIn(0f, 1f)
    val intensity = opticalStrength.coerceIn(0f, 1f)
    return GlassStyle.Material3(
        containerColor = surface.copy(alpha = 0.26f * tintScale),
        tint = surface.copy(alpha = 0.16f * tintScale),
    ) {
        optics(scaledOptics(blurRadius, depth, intensity))
        surfaceProfile(SurfaceProfile.Squircle)
        specularIntensity(0.48f * intensity)
        specularExponent(32f)
        chromaticAberrationStrength(0.16f * intensity)
        edgeShadow(Color.Black.copy(alpha = 0.08f * intensity))
        ambientResponse(response.ambientResponse)
        contrast(response.contrast)
        whitePoint(response.whitePoint)
        chromaMultiplier(response.chromaMultiplier)
        shape(containerShape)
    }
}

private fun scaledOptics(radius: Dp, depth: Float, scale: Float) = GlassDefaults.optics.copy(
    blurRadius = OpticalSizeValue.Fixed(radius * scale),
    depth = OpticalSizeValue.Fixed(depth),
    refractionStrength = 0.65f * scale,
    refractionHeightFraction = 0.22f,
    refractionDisplacement = 18.dp * scale,
    refractionDetailIntensity = 0.60f * scale,
    refractionFoldStrength = 0f,
    refractionProfile = RefractionProfile.Surface,
)

internal data class GlassAppearance(
    val ambientResponse: Float,
    val contrast: Float,
    val whitePoint: Float,
    val chromaMultiplier: Float,
)

internal fun glassAppearance(darkTheme: Boolean): GlassAppearance = when (darkTheme) {
    true -> GlassAppearance(0.08f, 0.08f, -0.22f, 1.1f)
    false -> GlassAppearance(0.15f, 0f, 0.55f, 1.5f)
}

internal fun chatGlassOpticalStrength(opacity: Float): Float {
    val bounded = opacity.coerceIn(0f, 1f)
    return sqrt(bounded)
}

internal const val CHAT_GLASS_BLUR_DP = 24

private val chatLayers = HazeSourceSelection.All.where { source -> chatChromeUsesSource(source.key) }

@Composable
internal fun Modifier.chatChromeGlass(
    hazeState: HazeState,
    shape: RoundedCornerShape,
    opacity: Float,
): Modifier = when {
    cleanPanelAlpha(opacity) == 0f -> this
    com.clma.app.powersave.LocalPowerSaving.current -> {
        val alpha = 0.5f + 0.4f * opacity.coerceIn(0f, 1f)
        background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = alpha))
    }
    else -> hazeGlass(
        input = HazeInput.Sources(hazeState, selection = chatLayers),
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
