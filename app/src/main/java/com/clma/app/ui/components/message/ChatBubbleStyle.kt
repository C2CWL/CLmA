package com.clma.app.ui.components.message

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.clma.app.data.datastore.AssistantBubbleMode
import com.clma.app.data.datastore.AssistantBubbleStyle
import com.clma.app.data.datastore.ChatLayout
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.ToolCallStyle
import com.clma.app.data.datastore.WallpaperPlateMode
import com.clma.app.data.datastore.effectiveChatLayout
import com.clma.app.ui.components.ui.ModernSurfaceCorner
import com.clma.app.ui.components.ui.ModernUserBubbleShape
import com.clma.app.ui.pages.chat.PHOTO_TEXT_PLATE_ALPHA
import com.clma.app.ui.pages.chat.assistantTextNeedsPhotoPlate

internal enum class BubbleRole { USER, ASSISTANT, THINKING }

data class ResolvedBubbleStyle(
    val showBubble: Boolean,
    val showPlate: Boolean,
    val fillWidth: Boolean,
    val defaultRadius: Dp,
    val defaultHorizontalPadding: Dp,
    val background: Color,
    val border: BorderStroke?,
    val shape: Shape,
    val padding: PaddingValues,
    val textColor: Color?,
    val textScale: Float,
    val blur: Dp,
)

private fun Long.rgb() = Color(toInt()).copy(alpha = 1f)

internal fun resolveBubbleStyle(
    display: DisplaySetting,
    dark: Boolean,
    role: BubbleRole,
    colors: ColorScheme,
    photoShown: Boolean = false,
    layout: ChatLayout = display.effectiveChatLayout,
): ResolvedBubbleStyle {
    val setting = display.chatBubble
    val theme = if (dark) setting.dark else setting.light
    val user = role == BubbleRole.USER
    val thinking = role == BubbleRole.THINKING && !setting.thinkingFollowsAssistant
    val custom = when {
        user -> theme.user
        thinking -> theme.thinking
        else -> theme.assistant
    }
    val modern = layout == ChatLayout.MODERN
    val gemini = layout == ChatLayout.GEMINI
    val capsule = display.toolCallStyle == ToolCallStyle.CAPSULE
    val bubble = user || thinking || when (setting.assistantBubbleMode) {
        AssistantBubbleMode.FOLLOW_LAYOUT -> display.showAssistantBubble && !gemini && !modern
        AssistantBubbleMode.ALWAYS -> true
        AssistantBubbleMode.NEVER -> false
    }
    val plate = assistantTextNeedsPhotoPlate(dark, photoShown, bubble, setting.wallpaperPlateMode)
    val customPlate = plate && setting.wallpaperPlateMode == WallpaperPlateMode.CUSTOM
    val fill = when {
        customPlate -> setting.plateColor?.rgb() ?: colors.surface
        plate -> colors.surface
        user && gemini -> colors.surfaceContainerHighest
        user -> colors.primaryContainer
        thinking && (modern || capsule) -> colors.surfaceContainer
        else -> colors.surfaceContainerHigh
    }
    val alpha = when {
        customPlate -> setting.plateOpacity ?: PHOTO_TEXT_PLATE_ALPHA
        plate -> PHOTO_TEXT_PLATE_ALPHA
        else -> custom.opacity ?: display.bubbleOpacity
    }
    val width = (custom.borderWidth ?: 0f).coerceIn(0f, 8f)
    // The editor shows the main corner and horizontal inset for asymmetric defaults.
    val radius = when {
        user && gemini -> 22.dp
        thinking && modern -> ModernSurfaceCorner
        thinking && capsule -> 20.dp
        else -> 16.dp
    }
    val shape = when {
        bubble && custom.cornerRadius != null -> RoundedCornerShape(custom.cornerRadius.coerceIn(0f, 48f).dp)
        user && gemini -> RoundedCornerShape(radius, radius, 6.dp, radius)
        user && modern -> ModernUserBubbleShape
        else -> RoundedCornerShape(radius)
    }
    val horizontal = when {
        user && modern -> 14.dp
        user && gemini || thinking -> 12.dp
        else -> 8.dp
    }
    val vertical = when {
        user && modern -> 10.dp
        thinking -> 4.dp
        else -> horizontal
    }
    val padding = when {
        !bubble && !plate -> PaddingValues(0.dp)
        bubble && custom.padding != null -> PaddingValues(custom.padding.coerceIn(0f, 32f).dp)
        else -> PaddingValues(horizontal = horizontal, vertical = vertical)
    }
    val frost = bubble && !user && !thinking && setting.assistantBubbleStyle == AssistantBubbleStyle.FROSTED
    return ResolvedBubbleStyle(
        showBubble = bubble,
        showPlate = plate,
        // FOLLOW_LAYOUT keeps the old natural width of short Markdown replies.
        fillWidth = !user && !thinking && setting.assistantBubbleMode == AssistantBubbleMode.ALWAYS &&
            !setting.assistantFitContent,
        defaultRadius = radius,
        defaultHorizontalPadding = horizontal,
        background = (if (bubble) custom.backgroundColor?.rgb() ?: fill else fill)
            .copy(alpha = alpha.coerceIn(0f, 1f)),
        border = if (bubble && width > 0f) BorderStroke(
            width.dp,
            (custom.borderColor?.rgb() ?: colors.outline).copy(alpha = (custom.borderOpacity ?: 1f).coerceIn(0f, 1f)),
        ) else null,
        shape = shape,
        padding = padding,
        textColor = custom.textColor?.rgb(),
        textScale = (custom.textScale ?: 1f).coerceIn(0.5f, 2f),
        blur = if (frost) (custom.blur ?: 14f).coerceIn(0f, 40f).dp else 0.dp,
    )
}
