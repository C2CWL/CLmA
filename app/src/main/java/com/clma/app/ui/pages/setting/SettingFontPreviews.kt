package com.clma.app.ui.pages.setting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.ui.components.message.BubbleRole
import com.clma.app.ui.components.message.ChatBubbleSurface
import com.clma.app.ui.components.message.resolveBubbleStyle
import com.clma.app.ui.theme.ChatTextScaleScope
import com.clma.app.ui.theme.FontScale
import com.clma.app.ui.theme.LocalBaseFontScale
import com.clma.app.ui.theme.rememberAppTypography
import com.clma.app.ui.theme.rememberChatFontFamily

@Composable
private fun PreviewFrame(label: Int, samples: @Composable ColumnScope.() -> Unit) {
    val palette = MaterialTheme.colorScheme
    val corners = RoundedCornerShape(16.dp)
    val frame = Modifier.fillMaxWidth()
        .clip(corners)
        .background(palette.surfaceContainerLow)
        .border(BorderStroke(1.dp, palette.outlineVariant), corners)
        .padding(12.dp)

    Column(frame, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), color = palette.primary, style = MaterialTheme.typography.labelMedium)
        samples()
    }
}

@Composable
internal fun ChatFontPreview(display: DisplaySetting) {
    val palette = MaterialTheme.colorScheme
    val isDark = palette.background.luminance() < 0.5f
    val family = rememberChatFontFamily(display)
    ChatTextScaleScope {
        val ratio = display.fontSizeRatio
        val sampleStyle = with(MaterialTheme.typography.bodyMedium) {
            copy(fontSize = fontSize * ratio, lineHeight = lineHeight * ratio, fontFamily = family)
        }
        PreviewFrame(R.string.setting_font_preview_chat_label) {
            val user = resolveBubbleStyle(display, isDark, BubbleRole.USER, palette)
            ChatBubbleSurface(user, Modifier.align(Alignment.End).widthIn(max = 280.dp)) {
                Text(stringResource(R.string.setting_font_preview_chat_user), style = sampleStyle)
            }

            val reply = resolveBubbleStyle(display, isDark, BubbleRole.ASSISTANT, palette)
            ChatBubbleSurface(reply) {
                Text(stringResource(R.string.setting_font_preview_chat_reply), style = sampleStyle)
            }
        }
    }
}

@Composable
private fun previewDensity(display: DisplaySetting): Density {
    val parent = LocalDensity.current
    val base = LocalBaseFontScale.current ?: parent.fontScale
    val scale = FontScale.effectiveFontScale(base, display.uiFontScale)
    return remember(parent, scale) {
        when (scale) {
            parent.fontScale -> parent
            else -> Density(parent.density, scale)
        }
    }
}

@Composable
internal fun UiFontPreview(display: DisplaySetting) {
    val density = previewDensity(display)
    val fonts = rememberAppTypography(display)
    val palette = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalDensity provides density) {
        MaterialTheme(typography = fonts, shapes = MaterialTheme.shapes, colorScheme = palette) {
            PreviewFrame(R.string.setting_font_preview_ui_label) {
                val styles = MaterialTheme.typography
                SampleRow {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.setting_font_preview_ui_title),
                            color = palette.onSurface,
                            style = styles.titleMedium,
                        )
                        Text(
                            stringResource(R.string.setting_font_preview_ui_summary),
                            color = palette.onSurfaceVariant,
                            style = styles.bodyMedium,
                        )
                    }
                    Switch(checked = true, onCheckedChange = null)
                }
                SampleRow {
                    FilledTonalButton(onClick = {}) {
                        Text(stringResource(R.string.setting_font_preview_ui_button), style = styles.labelLarge)
                    }
                    Text(
                        stringResource(R.string.setting_font_preview_ui_hint),
                        color = palette.onSurfaceVariant,
                        style = styles.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun SampleRow(content: @Composable RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
