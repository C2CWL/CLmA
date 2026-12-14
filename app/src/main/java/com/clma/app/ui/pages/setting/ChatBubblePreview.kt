package com.clma.app.ui.pages.setting

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.ui.components.message.BubbleRole
import com.clma.app.ui.components.message.ChatBubbleSurface
import com.clma.app.ui.components.message.resolveBubbleStyle
import com.clma.app.ui.pages.chat.CHAT_WALLPAPER_HAZE_KEY
import com.clma.app.ui.theme.rememberChatFontFamily
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.hugeicons.stroke.Translate
import me.rerere.hugeicons.stroke.VolumeHigh

@Composable
internal fun ChatBubblePreview(display: DisplaySetting, dark: Boolean, colors: ColorScheme) {
    val haze = rememberHazeState()
    val base = MaterialTheme.typography.bodyMedium
    val body = base.copy(
        fontFamily = rememberChatFontFamily(display),
        fontSize = base.fontSize * display.fontSizeRatio,
        lineHeight = base.lineHeight * display.fontSizeRatio,
    )
    val gradient = if (dark) listOf(Color(0xFF28435F), Color(0xFF583F61), Color(0xFF744939))
        else listOf(Color(0xFF9BB7D4), Color(0xFFC7A8C9), Color(0xFFF0B99A))
    fun resolve(role: BubbleRole) = resolveBubbleStyle(display, dark, role, colors, photoShown = true)

    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))) {
                Canvas(
                    Modifier.matchParentSize().hazeSource(haze, key = CHAT_WALLPAPER_HAZE_KEY)
                        .background(Brush.linearGradient(gradient))
                ) {
                    // Give the blur visible edges to soften even without a photo.
                    drawCircle(Color.White.copy(alpha = 0.14f), size.width * 0.36f, Offset(size.width, size.height * 0.72f))
                    drawCircle(Color.White.copy(alpha = 0.10f), size.width * 0.24f, Offset(0f, size.height * 0.58f))
                }
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(R.string.chat_bubble_preview),
                        Modifier.background(Color.Black.copy(alpha = 0.38f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    ChatBubbleSurface(resolve(BubbleRole.USER), Modifier.align(Alignment.End).widthIn(max = 280.dp)) {
                        Text(stringResource(R.string.chat_bubble_prompt), style = body)
                    }
                    ChatBubbleSurface(resolve(BubbleRole.THINKING), Modifier.fillMaxWidth(), haze) {
                        Text(stringResource(R.string.chat_bubble_thought), style = MaterialTheme.typography.labelMedium)
                        Text(stringResource(R.string.chain_of_thought_show_more_steps, 3), style = MaterialTheme.typography.labelSmall)
                    }
                    val reply = resolve(BubbleRole.ASSISTANT)
                    ChatBubbleSurface(reply, hazeState = haze) {
                        Text(stringResource(R.string.chat_bubble_reply), style = body)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        listOf(HugeIcons.Copy01, HugeIcons.Refresh03, HugeIcons.VolumeHigh, HugeIcons.Translate, HugeIcons.MoreVertical)
                            .forEach { Icon(it, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    }
                }
            }
        }
    }
}
