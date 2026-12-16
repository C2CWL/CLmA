package com.clma.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.hooks.rememberAmoledDarkMode
import com.clma.app.ui.hooks.rememberCurrentColorMode
import com.clma.app.ui.hooks.rememberUserSettingsState
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val lightExtendedPalette = lightExtendColors()
private val darkExtendedPalette = darkExtendColors()

val LocalExtendColors = compositionLocalOf { lightExtendedPalette }

val LocalDarkMode = compositionLocalOf { false }

/** Light / dark / follow-system choice. Serialized by name, so entry names must not change. */
@Serializable
enum class ColorMode {
    SYSTEM,
    LIGHT,
    DARK
}

/**
 * Colour scheme for the given settings and dark/light state. Priority:
 * random accent colour, then wallpaper dynamic colour (Android 12+), then the theme chosen by id
 * (built-in or user-made; unknown ids fall back to Sakura). AMOLED dark mode is applied last.
 */
@Composable
internal fun appColorScheme(settings: Settings, darkTheme: Boolean): ColorScheme {
    val amoledDarkMode by rememberAmoledDarkMode()

    val randomAccent = if (settings.randomThemeColor) rememberRandomThemeAccent().value else null
    val chosen = when {
        randomAccent != null -> remember(randomAccent, darkTheme) {
            CustomTheme(primaryColorArgb = randomAccent).generateColorScheme(dark = darkTheme)
        }

        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        else -> {
            val theme = findThemeById(settings.themeId, settings.customThemes)
                ?: findPresetTheme(settings.themeId)
            theme.getColorScheme(dark = darkTheme)
        }
    }
    return remember(darkTheme, amoledDarkMode, chosen) {
        chosen.withAmoledDarkMode(enabled = darkTheme && amoledDarkMode)
    }
}

private val appShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * App theme. The name is kept because it is referenced throughout the app.
 * Also sets the status and navigation bar icon colours for the duration of this theme and
 * restores the previous ones when it leaves, so nested themes do not leave wrong icon colours.
 */
@Composable
fun RikkahubTheme(
    colorMode: ColorMode = rememberCurrentColorMode(),
    content: @Composable () -> Unit
) {
    val settings by rememberUserSettingsState()

    val darkTheme = when (colorMode) {
        ColorMode.SYSTEM -> isSystemInDarkTheme()
        ColorMode.LIGHT -> false
        ColorMode.DARK -> true
    }
    val scheme = appColorScheme(settings, darkTheme)

    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view, darkTheme) {
            val controller = WindowCompat.getInsetsController((view.context as Activity).window, view)
            val savedStatusBars = controller.isAppearanceLightStatusBars
            val savedNavigationBars = controller.isAppearanceLightNavigationBars
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
            onDispose {
                controller.isAppearanceLightStatusBars = savedStatusBars
                controller.isAppearanceLightNavigationBars = savedNavigationBars
            }
        }
    }

    // Defaults leave typography unchanged and the font scale multiplier at 1.0.
    val typography = rememberAppTypography(settings.displaySetting)
    val (density, baseFontScale) = rememberAppDensity(settings.displaySetting)

    CompositionLocalProvider(
        LocalDarkMode provides darkTheme,
        LocalExtendColors provides if (darkTheme) darkExtendedPalette else lightExtendedPalette,
        LocalDensity provides density,
        LocalBaseFontScale provides baseFontScale,
    ) {
        MiuixTheme(
            colors = scheme.toMiuixColors(darkTheme),
            textStyles = typography.toMiuixTextStyles(),
        ) {
            MaterialExpressiveTheme(
                colorScheme = scheme,
                typography = typography,
                shapes = appShapes,
                content = content,
                motionScheme = MotionScheme.expressive(),
            )
        }
    }
}

val MaterialTheme.extendColors: ExtendColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendColors.current
