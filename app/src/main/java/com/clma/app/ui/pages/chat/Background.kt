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

// Keep at most one decoded static frame; a newly composed route can draw it before its
// own Coil request completes. Never substitute a different assistant or source.
internal class ChatWallpaperFrameCache<T : Any> {
    private data class Frame<T>(val assistantId: Uuid, val source: String, val image: T)

    private var last by mutableStateOf<Frame<T>?>(null)

    operator fun get(assistantId: Uuid, source: String): T? =
        last?.takeIf { it.assistantId == assistantId && it.source == source }?.image

    fun record(assistantId: Uuid, source: String, image: T) {
        last = Frame(assistantId, source, image)
    }

    fun invalidate(assistantId: Uuid, source: String, expected: T?) {
        if (expected != null && get(assistantId, source) === expected) last = null
    }
}

internal val LocalChatWallpaperFrameCache = staticCompositionLocalOf<ChatWallpaperFrameCache<BitmapImage>?> { null }

@Composable
internal fun AssistantBackground(
    setting: Settings,
    assistant: Assistant,
    modifier: Modifier,
    emptyConversation: Boolean = true,
    onStartupReady: (() -> Unit)? = null,
) {
    val dark = LocalDarkMode.current
    val bg = if (assistant.useGradientBackground) null else effectiveBackground(
        darkTheme = dark,
        background = assistant.background,
        darkBackground = assistant.darkBackground,
        lightBackground = assistant.lightBackground,
        mode = assistant.backgroundMode,
    )
    var settled by remember(bg) { mutableStateOf(false) }
    val localPending = bg != null && isLocalStartupWallpaper(bg) && !settled
    LaunchedEffect(onStartupReady, bg, localPending) {
        if (onStartupReady != null && !localPending) {
            // Let the ready layout/painter take effect before lifting the system overlay.
            withFrameNanos { }
            withFrameNanos { }
            onStartupReady()
        }
    }

    if (assistant.useGradientBackground) {
        if (setting.displaySetting.usesGeminiChatUi) {
            if (emptyConversation) {
                val accent = MaterialTheme.colorScheme.primary
                Canvas(modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = if (dark) 0.14f else 0.09f), Color.Transparent),
                            center = Offset(size.width * 0.5f, size.height * 0.22f),
                            radius = minOf(size.width * 0.8f, size.height * 0.42f),
                        ),
                    )
                }
            }
        } else {
            MeshGradientBackground(modifier = modifier)
        }
        return
    }
    if (bg != null) {
        val backgroundColor = MaterialTheme.colorScheme.background
        val backgroundOpacity = assistant.backgroundOpacity.coerceIn(0f, 1f)
        // Light theme: no veil (a white ramp is what washes a dark photo out).
        // Dark theme: the historical near-black ramp, which a dark photo absorbs.
        val scrim = wallpaperScrim(dark)
        val context = LocalContext.current
        val request = remember(context, bg) {
            // The splash already covers the initial load. Don't fade the photo in a second time.
            ImageRequest.Builder(context).data(bg).crossfade(false).build()
        }
        val frames = LocalChatWallpaperFrameCache.current
        val cached = if (settled) null else frames?.get(assistant.id, bg)
        Box(modifier = modifier) {
            if (cached != null) {
                Image(
                    painter = remember(cached, context) { cached.asPainter(context) },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(backgroundOpacity),
                )
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { state ->
                    (state.result.image as? BitmapImage)?.let { frames?.record(assistant.id, bg, it) }
                    settled = true
                },
                onError = {
                    frames?.invalidate(assistant.id, bg, cached)
                    settled = true
                },
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (cached != null) 0f else backgroundOpacity)
            )

            if (scrim.topAlpha > 0f || scrim.bottomAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    backgroundColor.copy(alpha = scrim.topAlpha),
                                    backgroundColor.copy(alpha = scrim.bottomAlpha),
                                )
                            )
                        )
                )
            }
        }
    }
}
