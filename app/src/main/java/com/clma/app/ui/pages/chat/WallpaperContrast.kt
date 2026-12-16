package com.clma.app.ui.pages.chat

import com.clma.app.data.datastore.WallpaperPlateMode
import com.clma.app.data.model.AssistantBackgroundMode

internal const val CHAT_WALLPAPER_HAZE_KEY = "chat_wallpaper"
internal const val CHAT_MESSAGES_HAZE_KEY = "chat_messages"
internal const val PHOTO_TEXT_PLATE_ALPHA = 0.92f
internal const val PHOTO_TITLE_PLATE_ALPHA = 0.86f

internal fun chatChromeUsesSource(key: Any?): Boolean {
    if (key == CHAT_WALLPAPER_HAZE_KEY) return true
    return key == CHAT_MESSAGES_HAZE_KEY
}

internal fun effectiveBackground(
    darkTheme: Boolean,
    background: String?,
    darkBackground: String?,
    lightBackground: String?,
    mode: AssistantBackgroundMode = AssistantBackgroundMode.AUTO,
): String? {
    val override = when (mode) {
        AssistantBackgroundMode.GENERAL -> null
        AssistantBackgroundMode.AUTO -> if (darkTheme) darkBackground else lightBackground
    }
    return override ?: background
}

internal fun chatPhotoShown(background: String?, useGradientBackground: Boolean): Boolean =
    if (background == null) false else !useGradientBackground

internal fun looseTextNeedsPhotoPlate(darkTheme: Boolean, photoShown: Boolean): Boolean =
    photoShown && !darkTheme

internal fun assistantTextNeedsPhotoPlate(
    darkTheme: Boolean,
    photoShown: Boolean,
    showAssistantBubble: Boolean,
    mode: WallpaperPlateMode = WallpaperPlateMode.AUTO,
): Boolean {
    if (mode == WallpaperPlateMode.OFF) return false
    if (!looseTextNeedsPhotoPlate(darkTheme, photoShown)) return false
    return !showAssistantBubble
}

internal data class WallpaperScrim(val topAlpha: Float, val bottomAlpha: Float)
internal data class TitleBarFade(val topAlpha: Float, val midAlpha: Float, val bottomAlpha: Float)
internal data class BottomBarFade(val topAlpha: Float, val midAlpha: Float, val bottomAlpha: Float)

internal fun wallpaperScrim(darkTheme: Boolean): WallpaperScrim = when {
    darkTheme -> WallpaperScrim(0.20f, 0.50f)
    else -> WallpaperScrim(0f, 0f)
}

internal fun titleBarFade(darkTheme: Boolean, photoShown: Boolean): TitleBarFade =
    when {
        looseTextNeedsPhotoPlate(darkTheme, photoShown) -> TitleBarFade(0.78f, 0.36f, 0f)
        else -> TitleBarFade(1f, 0.75f, 0f)
    }

internal fun bottomBarFade(
    darkTheme: Boolean,
    photoShown: Boolean,
    liquidGlass: Boolean = false,
): BottomBarFade = when {
    liquidGlass -> BottomBarFade(0f, 0f, 0f)
    looseTextNeedsPhotoPlate(darkTheme, photoShown) -> BottomBarFade(0f, 0.30f, 0.72f)
    else -> BottomBarFade(0f, 0.65f, 0.95f)
}
