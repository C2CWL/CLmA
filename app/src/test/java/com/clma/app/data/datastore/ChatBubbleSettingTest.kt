package com.clma.app.data.datastore

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.clma.app.ui.components.message.BubbleRole
import com.clma.app.ui.components.message.resolveBubbleStyle
import com.clma.app.ui.components.ui.ModernUserBubbleShape
import com.clma.app.utils.JsonInstant
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBubbleSettingTest {
    private val colors = lightColorScheme()
    private val layouts = listOf(ChatLayout.GEMINI, ChatLayout.CLEAN, ChatLayout.MODERN)

    @Test fun `empty and legacy displays inherit bubble defaults`() {
        val empty = JsonInstant.decodeFromString<DisplaySetting>("{}")
        assertEquals(ChatBubbleSetting(), empty.chatBubble)
        assertFalse(resolveBubbleStyle(empty, false, BubbleRole.ASSISTANT, colors).showBubble)
        val legacy = JsonInstant.decodeFromString<DisplaySetting>(
            """{"showAssistantBubble":true,"bubbleOpacity":0.3}"""
        )
        assertEquals(ChatBubbleSetting(), legacy.chatBubble)
        assertFalse(resolveBubbleStyle(legacy, false, BubbleRole.ASSISTANT, colors).showBubble)
        val clean = legacy.withChatLayout(ChatLayout.CLEAN)
        assertTrue(resolveBubbleStyle(clean, false, BubbleRole.ASSISTANT, colors).showBubble)
        for (role in BubbleRole.entries) {
            val style = resolveBubbleStyle(clean, false, role, colors)
            val fill = if (role == BubbleRole.USER) colors.primaryContainer else colors.surfaceContainerHigh
            assertEquals(fill.copy(alpha = 0.3f), style.background)
            assertEquals(RoundedCornerShape(16.dp), style.shape)
            assertEquals(
                if (role == BubbleRole.THINKING) PaddingValues(12.dp, 4.dp) else PaddingValues(8.dp),
                style.padding,
            )
            assertNull(style.border)
            assertNull(style.textColor)
            assertEquals(1f, style.textScale, 0f)
            assertEquals(0.dp, style.blur)
        }
    }

    @Test fun `all layouts honor explicit visibility and preserve the original switch when following`() {
        for (layout in layouts) {
            for (legacy in listOf(false, true)) {
                for (mode in AssistantBubbleMode.entries) {
                    val display = DisplaySetting(
                        chatLayout = layout,
                        showAssistantBubble = legacy,
                        chatBubble = ChatBubbleSetting(assistantBubbleMode = mode),
                    )
                    val expected = mode == AssistantBubbleMode.ALWAYS ||
                        (mode == AssistantBubbleMode.FOLLOW_LAYOUT && layout == ChatLayout.CLEAN && legacy)
                    val reply = resolveBubbleStyle(display, false, BubbleRole.ASSISTANT, colors, photoShown = true)
                    assertEquals(expected, reply.showBubble)
                    assertEquals(!expected, reply.showPlate)
                    assertEquals(if (expected) colors.surfaceContainerHigh else colors.surface.copy(alpha = 0.92f), reply.background)
                }
            }
        }
    }

    @Test fun `gemini and modern retain their distinct geometry and thinking fills`() {
        val gemini = DisplaySetting()
        val modern = gemini.withChatLayout(ChatLayout.MODERN)
        val capsule = gemini.copy(toolCallStyle = ToolCallStyle.CAPSULE)
        val user = resolveBubbleStyle(gemini, false, BubbleRole.USER, colors)
        assertEquals(colors.surfaceContainerHighest, user.background)
        assertEquals(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp), user.shape)
        assertEquals(PaddingValues(12.dp), user.padding)
        val tail = resolveBubbleStyle(modern, false, BubbleRole.USER, colors)
        assertEquals(colors.primaryContainer, tail.background)
        assertEquals(ModernUserBubbleShape, tail.shape)
        assertEquals(PaddingValues(14.dp, 10.dp), tail.padding)
        for ((display, radius) in listOf(modern to 12.dp, capsule to 20.dp)) {
            val card = resolveBubbleStyle(display, false, BubbleRole.THINKING, colors)
            assertEquals(colors.surfaceContainer, card.background)
            assertEquals(RoundedCornerShape(radius), card.shape)
        }
    }

    @Test fun `overrides round trip and apply only to the selected theme and linked roles`() {
        val bubble = ChatBubbleSetting(
            assistantBubbleMode = AssistantBubbleMode.ALWAYS,
            assistantBubbleStyle = AssistantBubbleStyle.FROSTED,
            dark = ChatBubbleThemeStyle(assistant = BubbleRoleStyle(backgroundColor = 0xff123456L, opacity = 0.4f, blur = 9f)),
            thinkingFollowsAssistant = true,
        )
        val json = JsonInstant.encodeToString(DisplaySetting(chatBubble = bubble))
        val decoded = JsonInstant.decodeFromString<DisplaySetting>(json)
        assertEquals(bubble, decoded.chatBubble)
        val reply = resolveBubbleStyle(decoded, true, BubbleRole.ASSISTANT, colors)
        assertEquals(Color(0xff123456).copy(alpha = 0.4f), reply.background)
        assertEquals(9.dp, reply.blur)
        assertTrue(reply.fillWidth)
        val fit = decoded.copy(chatBubble = bubble.copy(assistantFitContent = true))
        assertFalse(resolveBubbleStyle(fit, true, BubbleRole.ASSISTANT, colors).fillWidth)
        assertEquals(reply, resolveBubbleStyle(decoded, true, BubbleRole.THINKING, colors))
        assertEquals(colors.surfaceContainerHigh, resolveBubbleStyle(decoded, false, BubbleRole.ASSISTANT, colors).background)
    }

    @Test fun `custom backplate is independent of legacy opacity`() {
        val display = DisplaySetting(
            bubbleOpacity = 0.1f,
            chatBubble = ChatBubbleSetting(
                wallpaperPlateMode = WallpaperPlateMode.CUSTOM,
                plateColor = 0xffabcdefL,
                plateOpacity = 0.6f,
            ),
        )
        val reply = resolveBubbleStyle(display, false, BubbleRole.ASSISTANT, colors, photoShown = true)
        assertEquals(Color(0xffabcdef).copy(alpha = 0.6f), reply.background)
    }
}
