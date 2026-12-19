package com.clma.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.StyleRes
import androidx.core.splashscreen.R as SplashR
import com.clma.app.R
import com.clma.app.utils.AppIconStyle
import com.clma.app.utils.currentAppIcon

/**
 * Launch-screen (splash) style per visual style and colour mode.
 *
 * The system draws the splash before any app code runs, so it can't read the user's settings at
 * that moment. On Android 12+ (API 31) the app can, however, tell the system which splash theme
 * to use for the *next* cold starts ([android.window.SplashScreen.setSplashScreenTheme]); the
 * system persists that choice by theme *name*. So:
 *  - first launch after install: the manifest default
 *    (`Theme.CLmA.Splash.Claude`, Claude warm, light/dark following the system) is shown;
 *  - from the next cold start on: the splash matches the chosen style and colour mode.
 *
 * The style names in res/values/themes_splash.xml are persisted by the system — never rename them.
 */
enum class SplashStyle(
    val styleName: String,
    @StyleRes val styleRes: Int,
    @StyleRes private val obsidian: Int,
    @StyleRes private val aurora: Int,
    @StyleRes private val prism: Int,
) {
    CLAUDE(
        "Theme.CLmA.Splash.Claude",
        R.style.Theme_CLmA_Splash_Claude,
        R.style.Theme_CLmA_Splash_Claude_Obsidian,
        R.style.Theme_CLmA_Splash_Claude_Aurora,
        R.style.Theme_CLmA_Splash_Claude_Prism,
    ),
    CLAUDE_LIGHT(
        "Theme.CLmA.Splash.ClaudeLight",
        R.style.Theme_CLmA_Splash_ClaudeLight,
        R.style.Theme_CLmA_Splash_ClaudeLight_Obsidian,
        R.style.Theme_CLmA_Splash_ClaudeLight_Aurora,
        R.style.Theme_CLmA_Splash_ClaudeLight_Prism,
    ),
    CLAUDE_DARK(
        "Theme.CLmA.Splash.ClaudeDark",
        R.style.Theme_CLmA_Splash_ClaudeDark,
        R.style.Theme_CLmA_Splash_ClaudeDark_Obsidian,
        R.style.Theme_CLmA_Splash_ClaudeDark_Aurora,
        R.style.Theme_CLmA_Splash_ClaudeDark_Prism,
    ),
    GEMINI(
        "Theme.CLmA.Splash.Gemini",
        R.style.Theme_CLmA_Splash_Gemini,
        R.style.Theme_CLmA_Splash_Gemini_Obsidian,
        R.style.Theme_CLmA_Splash_Gemini_Aurora,
        R.style.Theme_CLmA_Splash_Gemini_Prism,
    ),
    GEMINI_LIGHT(
        "Theme.CLmA.Splash.GeminiLight",
        R.style.Theme_CLmA_Splash_GeminiLight,
        R.style.Theme_CLmA_Splash_GeminiLight_Obsidian,
        R.style.Theme_CLmA_Splash_GeminiLight_Aurora,
        R.style.Theme_CLmA_Splash_GeminiLight_Prism,
    ),
    GEMINI_DARK(
        "Theme.CLmA.Splash.GeminiDark",
        R.style.Theme_CLmA_Splash_GeminiDark,
        R.style.Theme_CLmA_Splash_GeminiDark_Obsidian,
        R.style.Theme_CLmA_Splash_GeminiDark_Aurora,
        R.style.Theme_CLmA_Splash_GeminiDark_Prism,
    );

    @StyleRes
    fun themeFor(icon: AppIconStyle): Int = when (icon) {
        AppIconStyle.DEFAULT -> styleRes
        AppIconStyle.OBSIDIAN -> obsidian
        AppIconStyle.AURORA -> aurora
        AppIconStyle.PRISM -> prism
    }

    companion object {
        /**
         * Splash for the given settings. Any theme other than the Gemini preset (other presets,
         * custom themes, dynamic colour) falls back to Claude warm. "Follow system" uses the
         * day/night style so the system picks light or dark at launch time.
         */
        fun resolve(themeId: String, dynamicColor: Boolean, colorMode: ColorMode): SplashStyle {
            val gemini = VisualStyle.current(themeId, dynamicColor) == VisualStyle.GEMINI
            return when (colorMode) {
                ColorMode.SYSTEM -> if (gemini) GEMINI else CLAUDE
                ColorMode.LIGHT -> if (gemini) GEMINI_LIGHT else CLAUDE_LIGHT
                ColorMode.DARK -> if (gemini) GEMINI_DARK else CLAUDE_DARK
            }
        }
    }
}

private const val SPLASH_PREFS = "splash_theme"
private const val KEY_APPLIED = "applied_style"
private const val TAG = "SplashTheme"

// #770 stored the full resource entry, including an optional launcher suffix.
internal fun savedSplashStyle(name: String?): SplashStyle =
    SplashStyle.entries.firstOrNull {
        name == it.styleName || name?.startsWith(it.styleName + ".") == true
    } ?: SplashStyle.CLAUDE

internal fun Context.launchSplashTheme(): Int {
    val name = getSharedPreferences(SPLASH_PREFS, Context.MODE_PRIVATE).getString(KEY_APPLIED, null)
    return savedSplashStyle(name).themeFor(currentAppIcon(this))
}

// Read the same day/night resources as the starting window. An unstarted AVD shows
// the full-size, opaque launcher foreground, ready for the exit or preview.
internal class SplashArtwork(context: Context, @StyleRes themeId: Int) {
    val background: Int
    val circle: Int
    val glyph: android.graphics.drawable.Drawable

    init {
        val theme = context.resources.newTheme().apply { applyStyle(themeId, true) }
        fun resource(attr: Int): Int {
            val value = android.util.TypedValue()
            check(theme.resolveAttribute(attr, value, true))
            return value.resourceId
        }
        background = context.getColor(resource(SplashR.attr.windowSplashScreenBackground))
        circle = context.getColor(resource(SplashR.attr.windowSplashScreenIconBackgroundColor))
        glyph = requireNotNull(context.getDrawable(resource(SplashR.attr.windowSplashScreenAnimatedIcon)))
    }
}

fun Activity.syncSplashTheme(style: SplashStyle) {
    // Keep a local copy even on pre-S and when the system ignores the request.
    getSharedPreferences(SPLASH_PREFS, Context.MODE_PRIVATE).edit()
        .putString(KEY_APPLIED, style.styleName).apply()
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    try {
        // A local preference cannot confirm that PackageManager retained the override.
        applySplashTheme(style.themeFor(currentAppIcon(this)))
    } catch (e: Exception) {
        Log.w(TAG, "setSplashScreenTheme failed", e)
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun Activity.applySplashTheme(@StyleRes themeId: Int) {
    splashScreen.setSplashScreenTheme(
        if (themeId == SplashStyle.CLAUDE.styleRes) Resources.ID_NULL else themeId,
    )
}
