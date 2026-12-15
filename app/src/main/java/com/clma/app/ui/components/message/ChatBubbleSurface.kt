package com.clma.app.ui.components.message

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

internal val LocalBubbleTextColor = compositionLocalOf<Color?> { null }

@Composable
internal fun ChatBubbleSurface(
    style: ResolvedBubbleStyle,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    content: @Composable () -> Unit,
) {
    val body = @Composable {
        val density = LocalDensity.current
        val scaled = if (style.textScale == 1f) density else {
            Density(density.density, density.fontScale * style.textScale)
        }
        val text = LocalTextStyle.current
        CompositionLocalProvider(
            LocalBubbleTextColor provides style.textColor,
            LocalContentColor provides (style.textColor ?: LocalContentColor.current),
            LocalTextStyle provides (style.textColor?.let { text.copy(color = it) } ?: text),
            LocalDensity provides scaled,
            content = content,
        )
    }
    if (!style.showBubble && !style.showPlate) {
        body()
        return
    }
    val frame = if (style.fillWidth) modifier.fillMaxWidth() else modifier
    val surface = @Composable { outer: Modifier ->
        Surface(
            modifier = outer,
            shape = style.shape,
            color = style.background,
            border = style.border,
        ) {
            Column(Modifier.padding(style.padding)) { body() }
        }
    }
    // Reuse the wallpaper-only Haze source. The Surface supplies the tint even on pre-31 devices.
    // 省电模式：毛玻璃退回普通半透明气泡。
    if (style.blur > 0.dp && hazeState != null && !com.clma.app.powersave.LocalPowerSaving.current) {
        WallpaperContrastPlate(
            photoShown = true,
            hazeState = hazeState,
            frostTintAlpha = 0f,
            frostBlur = style.blur,
            flatAlpha = 0f,
            modifier = frame,
            shape = style.shape,
        ) { surface(Modifier) }
    } else {
        surface(frame)
    }
}
