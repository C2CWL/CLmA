package com.clma.app.ui.pages.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.compose.asPainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.usesGeminiChatUi
import com.clma.app.data.model.Assistant
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.ui.theme.isLocalStartupWallpaper
import kotlin.uuid.Uuid

internal class ChatWallpaperFrameCache<T : Any> {
    private var frame by mutableStateOf<Triple<Uuid, String, T>?>(null)

    operator fun get(assistantId: Uuid, source: String): T? {
        val (owner, path, bitmap) = frame ?: return null
        return if (owner == assistantId && path == source) bitmap else null
    }

    fun record(assistantId: Uuid, source: String, image: T) {
        frame = Triple(assistantId, source, image)
    }

    fun invalidate(assistantId: Uuid, source: String, expected: T?) {
        // A late failure must leave a newer decode intact.
        if (expected == null || this[assistantId, source] !== expected) return
        frame = null
    }
}

internal val LocalChatWallpaperFrameCache =
    staticCompositionLocalOf<ChatWallpaperFrameCache<BitmapImage>?> { null }

private fun Assistant.photoSource(dark: Boolean): String? {
    if (useGradientBackground) return null
    return effectiveBackground(dark, background, darkBackground, lightBackground, backgroundMode)
}

@Composable
internal fun AssistantBackground(
    setting: Settings,
    assistant: Assistant,
    modifier: Modifier,
    emptyConversation: Boolean = true,
    onStartupReady: (() -> Unit)? = null,
) {
    val dark = LocalDarkMode.current
    val source = assistant.photoSource(dark)
    var finished by remember(source) { mutableStateOf(false) }
    val waiting = source != null && isLocalStartupWallpaper(source) && !finished
    LaunchedEffect(onStartupReady, source, waiting) {
        val ready = onStartupReady ?: return@LaunchedEffect
        if (waiting) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        ready()
    }

    when {
        assistant.useGradientBackground -> when {
            !setting.displaySetting.usesGeminiChatUi -> MeshGradientBackground(modifier = modifier)
            emptyConversation -> EmptyChatGlow(modifier, dark)
        }
        source != null -> WallpaperPhoto(modifier, assistant, source, dark, finished) {
            finished = true
        }
    }
}

@Composable
private fun EmptyChatGlow(modifier: Modifier, dark: Boolean) {
    val tint = MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.14f else 0.09f)
    Canvas(modifier.fillMaxSize()) {
        val glow = Brush.radialGradient(
            colors = listOf(tint, Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.22f),
            radius = minOf(size.width * 0.8f, size.height * 0.42f),
        )
        drawRect(brush = glow)
    }
}

@Composable
private fun WallpaperPhoto(
    modifier: Modifier,
    assistant: Assistant,
    source: String,
    dark: Boolean,
    finished: Boolean,
    onFinished: () -> Unit,
) {
    val base = MaterialTheme.colorScheme.background
    val opacity = assistant.backgroundOpacity.coerceIn(0f, 1f)
    val veil = wallpaperScrim(dark)
    val context = LocalContext.current
    val request = remember(context, source) {
        ImageRequest.Builder(context)
            .data(source)
            .crossfade(false)
            .build()
    }
    val cache = LocalChatWallpaperFrameCache.current
    val preview = if (!finished) cache?.get(assistant.id, source) else null
    val full = Modifier.fillMaxSize()

    Box(modifier) {
        preview?.let { bitmap ->
            val painter = remember(bitmap, context) { bitmap.asPainter(context) }
            Image(painter, null, full.alpha(opacity), contentScale = ContentScale.Crop)
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            modifier = full.alpha(if (preview == null) opacity else 0f),
            contentScale = ContentScale.Crop,
            onSuccess = { loaded ->
                val bitmap = loaded.result.image
                if (bitmap is BitmapImage) cache?.record(assistant.id, source, bitmap)
                onFinished()
            },
            onError = {
                cache?.invalidate(assistant.id, source, preview)
                onFinished()
            },
        )
        if (veil.topAlpha > 0f || veil.bottomAlpha > 0f) {
            val stops = listOf(base.copy(alpha = veil.topAlpha), base.copy(alpha = veil.bottomAlpha))
            Box(full.background(Brush.verticalGradient(stops)))
        }
    }
}
