package com.clma.app.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import com.clma.app.data.datastore.ChatFontFamily
import com.clma.app.data.datastore.DisplaySetting
import java.io.File

val LocalChatFontFamily = staticCompositionLocalOf<FontFamily?> { null }

/** Provides the chat font family and the chat-only text scale to the chat content. */
@Composable
fun ChatFontProvider(
    displaySetting: DisplaySetting,
    content: @Composable () -> Unit,
) {
    val family = rememberChatFontFamily(displaySetting)
    CompositionLocalProvider(LocalChatFontFamily provides family) {
        ChatTextScaleScope(content)
    }
}

/**
 * Runs [content] with the UI font size cancelled: Density.fontScale goes back to the system
 * font scale, so text in here is sized by the system scale and the chat font size slider only.
 * dp layout is untouched. Everything outside (top bar, input, settings, menus) keeps the UI
 * font size.
 */
@Composable
fun ChatTextScaleScope(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val chatScale = FontScale.chatAreaFontScale(density.fontScale, LocalBaseFontScale.current)
    val chatDensity = remember(density, chatScale) {
        if (chatScale == density.fontScale) density else Density(density.density, chatScale)
    }
    CompositionLocalProvider(LocalDensity provides chatDensity) {
        content()
    }
}

@Composable
fun rememberChatFontFamily(displaySetting: DisplaySetting): FontFamily {
    val context = LocalContext.current
    val family = displaySetting.chatFontFamily
    val customPath = displaySetting.chatCustomFontPath
    return remember(family, customPath) { displaySetting.resolveChatFontFamily(context) }
}

fun DisplaySetting.resolveChatFontFamily(context: Context): FontFamily =
    FontChoice(chatFontFamily, chatCustomFontPath).toFontFamily(context)

/** The app-wide UI font ([DisplaySetting.uiFontFamily]); same rules as the chat font. */
fun DisplaySetting.resolveUiFontFamily(context: Context): FontFamily =
    FontChoice(uiFontFamily, uiCustomFontPath).toFontFamily(context)

/** Resolves the native [Typeface] for the chat font, or null for system default. */
fun DisplaySetting.resolveChatTypeface(context: Context): Typeface? =
    FontChoice(chatFontFamily, chatCustomFontPath).toTypeface(context)

/** Resolves the native [Typeface] for the app-wide UI font, or null for system default. */
fun DisplaySetting.resolveUiTypeface(context: Context): Typeface? =
    FontChoice(uiFontFamily, uiCustomFontPath).toTypeface(context)

/** A font selection plus the custom font file path that only matters for [ChatFontFamily.CUSTOM]. */
private class FontChoice(val family: ChatFontFamily, val customPath: String) {
    fun toFontFamily(context: Context): FontFamily = when (family) {
        ChatFontFamily.DEFAULT -> FontFamily.Default
        ChatFontFamily.SERIF -> FontFamily.Serif
        ChatFontFamily.MONOSPACE -> FontFamily.Monospace
        ChatFontFamily.CUSTOM -> customFontFamily(context) ?: FontFamily.Default
    }

    /** Null means "use the platform default typeface". */
    fun toTypeface(context: Context): Typeface? = when (family) {
        ChatFontFamily.DEFAULT -> null
        ChatFontFamily.SERIF -> Typeface.SERIF
        ChatFontFamily.MONOSPACE -> Typeface.MONOSPACE
        ChatFontFamily.CUSTOM -> customFontFile(context)?.let { file ->
            runCatching { Typeface.createFromFile(file) }.getOrNull()
        }
    }

    private fun customFontFile(context: Context): File? =
        resolveFilesDirFile(context, customPath)?.takeIf { it.isFile }

    private fun customFontFamily(context: Context): FontFamily? {
        val file = customFontFile(context) ?: return null
        // Validate with the platform loader first; an unreadable font falls back to default.
        return runCatching {
            Typeface.createFromFile(file)
            FontFamily(Font(file))
        }.getOrNull()
    }
}

/**
 * Resolves [relativePath] inside the app files directory. Returns null for blank paths, for paths
 * that escape the files directory (e.g. via ".."), and when canonicalization fails.
 */
internal fun resolveFilesDirFile(context: Context, relativePath: String): File? {
    if (relativePath.isBlank()) return null
    val root = runCatching { context.filesDir.canonicalFile }.getOrNull() ?: return null
    val candidate = runCatching { File(root, relativePath).canonicalFile }.getOrNull() ?: return null
    val inside = candidate.path.startsWith(root.path + File.separator)
    return if (inside) candidate else null
}
