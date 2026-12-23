package com.clma.app.ui.pages.setting

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.clma.app.R
import com.clma.app.data.datastore.ChatLayout
import com.clma.app.data.datastore.DrawerOpeningMode
import com.clma.app.data.datastore.DrawerStyle
import com.clma.app.data.datastore.PopupMenuStyle
import com.clma.app.data.datastore.ToolCallStyle
import com.clma.app.ui.theme.ColorMode
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.utils.AppIconStyle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Tick01

@Composable
internal fun <T> OptionPreviewRow(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    preview: @Composable (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = SettingsDesign.CardShape
    Row(
        modifier.fillMaxWidth().padding(top = 10.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val active = selected == option
            Surface(
                shape = shape,
                color = SettingsDesign.card(),
                modifier = Modifier.weight(1f).clip(shape)
                    .border(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outlineVariant, shape)
                    .selectable(active, role = Role.RadioButton) { onSelect(option) },
            ) {
                Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceContainerLow),
                    ) {
                        preview(option)
                        if (active) SelectionTick(Modifier.align(Alignment.TopEnd))
                    }
                    PreviewLabel(label(option), active)
                }
            }
        }
    }
}

@Composable
private fun SelectionTick(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Icon(
        HugeIcons.Tick01,
        contentDescription = null,
        tint = colors.onPrimary,
        modifier = modifier.size(18.dp).background(colors.primary, CircleShape).padding(2.dp),
    )
}

@Composable
private fun PreviewLabel(text: String, active: Boolean) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center,
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
internal fun AppIconPreviewRow(selected: AppIconStyle, onSelect: (AppIconStyle) -> Unit) {
    val context = LocalContext.current
    val pixels = with(LocalDensity.current) { 56.dp.roundToPx() }
    val shape = RoundedCornerShape(22)
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AppIconStyle.entries.forEach { style ->
            val active = selected == style
            val id = style.launcherIconRes()
            val bitmap = remember(context, id, pixels) {
                ContextCompat.getDrawable(context, id)?.toBitmap(pixels, pixels)?.asImageBitmap()
            }
            Column(
                Modifier.weight(1f).clip(SettingsDesign.CardShape)
                    .selectable(active, role = Role.RadioButton) { onSelect(style) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.widthIn(max = 64.dp).fillMaxWidth().aspectRatio(1f)) {
                    Box(
                        Modifier.fillMaxSize()
                            .border(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outlineVariant, shape)
                            .padding(4.dp).clip(shape),
                    ) {
                        if (bitmap != null) Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize())
                    }
                    if (active) SelectionTick(Modifier.align(Alignment.BottomEnd))
                }
                PreviewLabel(stringResource(style.labelRes), active)
            }
        }
    }
}

// Fit a 96-unit-high drawing into narrow cards without distorting circles or corners.
@Composable
private fun Miniature(width: Float, draw: DrawScope.(ColorScheme) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxSize()) {
        val factor = minOf(size.width / width, size.height / 96f)
        translate((size.width - width * factor) / 2, (size.height - 96f * factor) / 2) {
            scale(factor, factor, Offset.Zero) { draw(colors) }
        }
    }
}

private fun DrawScope.bar(color: Color, x: Int, y: Int, w: Int, h: Int = 3, radius: Int = h / 2) {
    drawRoundRect(color, Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()), CornerRadius(radius.toFloat()))
}

@Composable
internal fun ChatLayoutPreview(layout: ChatLayout) {
    Miniature(80f) { c ->
        val modern = layout == ChatLayout.MODERN
        val gemini = layout == ChatLayout.GEMINI
        val ink = c.onSurfaceVariant
        if (modern) bar(c.surfaceContainerHighest, 5, 5, 70, 16, 7)
        if (layout == ChatLayout.CLEAN) bar(c.surfaceContainerHigh, 0, 0, 80, 21, 0)
        bar(ink, 10, 10, 7, 2)
        bar(ink, 10, 14, 5, 2)
        bar(ink, 26, 11, 28)
        bar(if (modern) c.primaryContainer else c.secondaryContainer, 38, 26, 36, 12)
        bar(if (modern) c.onPrimaryContainer else c.onSecondaryContainer, 45, 31, 22, 2)
        bar(ink, 10, 44, 59)
        bar(ink, 10, 50, 54)
        bar(ink, 10, 56, 33)
        if (gemini) {
            bar(c.surfaceContainerHighest, 5, 74, 70, 17)
            bar(ink, 12, 81, 27)
            drawCircle(c.primary, 4f, Offset(66f, 82f))
        } else {
            bar(c.surfaceContainerHighest, if (modern) 5 else 0, 65, if (modern) 70 else 80,
                if (modern) 26 else 31, if (modern) 9 else 0)
            bar(ink, 12, 71, 29, 2)
            repeat(3) { drawCircle(ink, 2.5f, Offset(15f + it * 9, 83f)) }
            drawCircle(c.primary, 4f, Offset(65f, 83f))
        }
    }
}

@Composable
internal fun DrawerStylePreview(style: DrawerStyle) {
    Miniature(112f) { c ->
        if (style == DrawerStyle.COMPACT || style == DrawerStyle.DOCK) {
            val dock = style == DrawerStyle.DOCK
            drawCircle(c.primary, 6f, Offset(14f, 12f))
            bar(c.onSurface, 26, 8, 48, 4)
            bar(c.outline, 26, 15, 34)
            val searchY = if (dock) 78 else 24
            bar(c.surfaceContainerHighest, 8, searchY, 76, 12, 5)
            bar(c.onSurfaceVariant, 14, searchY + 5, 40)
            bar(c.primary, 90, searchY, 12, 12, 4)
            repeat(if (dock) 3 else 5) { i ->
                val y = (if (dock) 25 else 42) + i * 11
                bar(c.onSurfaceVariant, 10, y, 68 - i % 2 * 18)
                bar(c.outline, 86, y, 14)
            }
            if (dock) repeat(5) { drawCircle(c.primary, 5f, Offset(15f + it * 19, 66f)) }
            return@Miniature
        }
        val rail = style == DrawerStyle.RAIL
        if (rail) {
            bar(c.surfaceContainerHighest, 4, 5, 23, 86, 9)
            bar(c.primary, 34, 12, 40, 5)
        } else {
            bar(c.primaryContainer, 6, 5, 100, 23, 8)
            drawCircle(c.primary, 7f, Offset(19f, 16f))
            bar(c.onPrimaryContainer, 32, 14, 47, 4)
        }
        repeat(4) {
            val center = if (rail) Offset(15f, 18f + it * 19) else Offset(15f + it * 21, 40f)
            drawCircle(if (it == 0) c.primary else c.outline, 6f, center)
        }
        val x = if (rail) 34 else 9
        repeat(if (rail) 5 else 3) {
            val y = (if (rail) 28 else 54) + it * 13
            bar(c.outline, x, y, 5, 5)
            bar(c.onSurfaceVariant, x + 10, y + 1, 53 - it % 2 * 16)
        }
    }
}

@Composable
internal fun DrawerOpeningModePreview(mode: DrawerOpeningMode) {
    Miniature(82f) { c ->
        val overlay = mode == DrawerOpeningMode.OVERLAY
        bar(c.outline, 6, 3, 70, 90, 10)
        bar(c.surface, 8, 5, 66, 86, 8)
        clipRect(8f, 9f, 74f, 87f) {
            translate(if (overlay) 0f else 37f, 0f) {
                bar(c.onSurface, 14, 13, 24)
                bar(c.primaryContainer, 40, 24, 29, 12)
                bar(c.onSurfaceVariant, 14, 43, 52)
                bar(c.onSurfaceVariant, 14, 50, 43)
                bar(c.surfaceContainerHighest, 12, 73, 58, 12)
            }
        }
        if (overlay) bar(c.scrim.copy(alpha = 0.38f), 8, 5, 66, 86, 8)
        bar(c.surfaceContainerHighest, 8, 5, 37, 86, 8)
        drawCircle(c.primary, 5f, Offset(19f, 17f))
        repeat(5) { bar(c.onSurfaceVariant, 14, 31 + it * 10, 24 - it % 2 * 7) }
    }
}

@Composable
internal fun PopupMenuStylePreview(style: PopupMenuStyle) {
    Miniature(112f) { c ->
        val expressive = style == PopupMenuStyle.EXPRESSIVE
        if (expressive) {
            bar(c.surfaceContainerHighest, 9, 4, 94, 88, 20)
        } else {
            bar(c.surfaceContainerHighest, 13, 15, 86, 66, 4)
        }
        repeat(3) {
            val y = 48 + (it - 1) * if (expressive) 26 else 20
            if (expressive) bar(c.surface, 15, y - 11, 82, 22, 10)
            drawCircle(c.primary, 4f, Offset(28f, y.toFloat()))
            bar(c.onSurfaceVariant, 39, y - 2, 43 - it * 6, 4)
        }
    }
}

@Composable
internal fun ToolCallStylePreview(style: ToolCallStyle) {
    Miniature(120f) { c ->
        if (style == ToolCallStyle.CAPSULE) {
            bar(c.surfaceContainer, 2, 6, 116, 84, 20)
            repeat(3) {
                val y = 15 + it * 23
                bar(c.secondaryContainer, 12, y, 89 - it % 2 * 17, 19)
                drawCircle(c.onSecondaryContainer, 3f, Offset(22f, y + 9f))
                bar(c.onSecondaryContainer, 31, y + 8, 52 - it % 2 * 17)
            }
        } else {
            bar(c.outline, 14, 16, 2, 56)
            repeat(3) {
                val y = 16 + it * 28
                drawCircle(c.primary, 4f, Offset(15f, y.toFloat()))
                bar(c.onSurface, 26, y - 2, 53 - it * 6, 4)
                bar(c.outline, 26, y + 7, 79 - it * 9)
            }
        }
    }
}

@Composable
internal fun ColorModePreview(mode: ColorMode) {
    Miniature(64f) { _ ->
        val light = Color(0xFFF9FAFF)
        val dark = Color(0xFF202331)
        bar(Color(0xFF858A99), 5, 3, 54, 90, 10)
        fun screen(background: Color, ink: Color) {
            bar(background, 7, 5, 50, 86, 8)
            bar(ink, 26, 9, 12, 2)
            bar(ink, 13, 21, 30, 5)
            bar(ink.copy(alpha = 0.14f), 12, 32, 40, 21, 5)
            bar(ink, 13, 60, 38)
            bar(ink, 13, 67, 30)
            bar(ink, 23, 85, 18, 2)
        }
        when (mode) {
            ColorMode.LIGHT -> screen(light, dark)
            ColorMode.DARK -> screen(dark, light)
            ColorMode.SYSTEM -> {
                screen(light, dark)
                clipRect(left = 32f) { screen(dark, light) }
            }
        }
    }
}

internal fun AppIconStyle.launcherIconRes() = when (this) {
    AppIconStyle.DEFAULT -> R.mipmap.ic_launcher_clma
    AppIconStyle.OBSIDIAN -> R.mipmap.ic_launcher_obsidian
    AppIconStyle.AURORA -> R.mipmap.ic_launcher_aurora
    AppIconStyle.PRISM -> R.mipmap.ic_launcher_prism
}
