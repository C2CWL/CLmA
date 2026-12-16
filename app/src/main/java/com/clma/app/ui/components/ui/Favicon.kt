package com.clma.app.ui.components.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Link01
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val FAVICON_SERVICE = "https://favicone.com/"

private fun hostOf(url: String): String? = url.toHttpUrlOrNull()?.host

/** 20dp site icon for [url], loaded from the favicon service by host; a link icon while loading or on failure. */
@Composable
fun Favicon(
    url: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(25),
) {
    val iconUrl = remember(url) { hostOf(url)?.let { FAVICON_SERVICE + it } }
    val linkIcon = rememberVectorPainter(HugeIcons.Link01)
    AsyncImage(
        model = iconUrl,
        modifier = modifier
            .size(20.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        placeholder = linkIcon,
        fallback = linkIcon,
    )
}

/** Up to three overlapping circular favicons, one per distinct host, later ones drawn on top. */
@Composable
fun FaviconRow(
    urls: List<String>,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    val shown = remember(urls) { urls.distinctBy(::hostOf) }.take(3)
    Layout(
        modifier = modifier,
        content = {
            shown.forEachIndexed { index, url ->
                Favicon(
                    url = url,
                    modifier = Modifier
                        .shadow(1.dp, CircleShape)
                        .zIndex(index.toFloat())
                        .size(size),
                    shape = CircleShape,
                )
            }
        },
    ) { measurables, constraints ->
        val placed = measurables.map { it.measure(constraints) }
        val iconPx = size.roundToPx()
        val overlapPx = 4.dp.roundToPx()
        val step = iconPx - overlapPx
        val width = if (placed.isEmpty()) 0 else iconPx + (placed.size - 1) * step
        val height = placed.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            placed.forEachIndexed { index, placeable ->
                placeable.placeRelative(x = index * step, y = 0)
            }
        }
    }
}
