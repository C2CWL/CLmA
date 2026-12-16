package com.clma.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.StyleRes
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

/**
 * Tells the system which splash to show on the next cold start (API 31+, no-op below). Only
 * calls into the system when the wanted style differs from the last one applied, so it is cheap
 * to call on every start and on every theme change.
 */
fun Activity.syncSplashTheme(style: SplashStyle) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    try {
        val themeId = style.themeFor(currentAppIcon(this))
        val name = resources.getResourceEntryName(themeId)
        val prefs = getSharedPreferences(SPLASH_PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_APPLIED, null) == name) return
        applySplashTheme(themeId)
        prefs.edit().putString(KEY_APPLIED, name).apply()
    } catch (e: Exception) {
        // OEM builds may reject the call; the manifest default still shows, nothing else breaks.
        Log.w(TAG, "setSplashScreenTheme failed", e)
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun Activity.applySplashTheme(@StyleRes themeId: Int) {
    splashScreen.setSplashScreenTheme(
        if (themeId == SplashStyle.CLAUDE.styleRes) Resources.ID_NULL else themeId,
    )
}
