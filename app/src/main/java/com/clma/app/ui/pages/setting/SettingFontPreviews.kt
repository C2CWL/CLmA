package com.clma.app.ui.pages.setting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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

/**
 * Live preview for the chat font: a user bubble and an assistant bubble drawn with the chosen chat
 * font, the chat font size and the current bubble style. Chat text ignores the UI font size, so
 * the sample is drawn inside [ChatTextScaleScope], exactly like the real chat list.
 */
@Composable
internal fun ChatFontPreview(display: DisplaySetting) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val fontFamily = rememberChatFontFamily(display)
    ChatTextScaleScope {
        val base = MaterialTheme.typography.bodyMedium
        val body = base.copy(
            fontFamily = fontFamily,
            fontSize = base.fontSize * display.fontSizeRatio,
            lineHeight = base.lineHeight * display.fontSizeRatio,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceContainerLow)
                .border(BorderStroke(1.dp, colors.outlineVariant), RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.setting_font_preview_chat_label),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
            )
            ChatBubbleSurface(
                resolveBubbleStyle(display, dark, BubbleRole.USER, colors),
                Modifier.align(Alignment.End).widthIn(max = 280.dp),
            ) {
                Text(stringResource(R.string.setting_font_preview_chat_user), style = body)
            }
            ChatBubbleSurface(resolveBubbleStyle(display, dark, BubbleRole.ASSISTANT, colors)) {
                Text(stringResource(R.string.setting_font_preview_chat_reply), style = body)
            }
        }
    }
}

/**
 * Live preview for the interface font: a small settings row and a button drawn with the chosen UI
 * font and the UI font size. It follows the unsaved choice on this page, so it updates at once.
 */
@Composable
internal fun UiFontPreview(display: DisplaySetting) {
    val outer = LocalDensity.current
    val systemScale = LocalBaseFontScale.current ?: outer.fontScale
    val fontScale = FontScale.effectiveFontScale(systemScale, display.uiFontScale)
    val density = remember(outer, fontScale) {
        if (fontScale == outer.fontScale) outer else Density(outer.density, fontScale)
    }
    val typography = rememberAppTypography(display)
    val colors = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalDensity provides density) {
        MaterialTheme(colorScheme = colors, shapes = MaterialTheme.shapes, typography = typography) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainerLow)
                    .border(BorderStroke(1.dp, colors.outlineVariant), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.setting_font_preview_ui_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.setting_font_preview_ui_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.setting_font_preview_ui_summary),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Switch(checked = true, onCheckedChange = null)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FilledTonalButton(onClick = {}) {
                        Text(
                            text = stringResource(R.string.setting_font_preview_ui_button),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Text(
                        text = stringResource(R.string.setting_font_preview_ui_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
