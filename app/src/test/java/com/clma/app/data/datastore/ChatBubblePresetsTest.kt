package com.clma.app.data.datastore

import com.clma.app.ui.pages.setting.BubbleHsv
import com.clma.app.ui.pages.setting.bubbleHsv
import com.clma.app.ui.pages.setting.formatBubbleHex
import com.clma.app.ui.pages.setting.parseBubbleHex
import com.clma.app.utils.JsonInstant
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBubblePresetsTest {
    private val edited = ChatBubbleSetting(
        dark = ChatBubbleThemeStyle(thinking = BubbleRoleStyle(padding = 11f)),
        assistantFitContent = true,
        thinkingFollowsAssistant = true,
    )
    private val custom = CustomBubblePreset("mine", "My preset", edited.appearance())

    @Test fun `built-ins replace all appearance fields and match exactly`() {
        assertEquals("default", matchPreset(ChatBubbleSetting()))
        assertEquals(
            listOf("default", "clear_glass", "soft_frost", "dark_glass", "warm_paper", "mint", "lavender", "high_contrast"),
            builtInBubblePresets.keys.toList(),
        )
        val initial = edited.copy(
            wallpaperPlateMode = WallpaperPlateMode.CUSTOM,
            plateColor = 0xFF123456L,
            plateOpacity = 0.4f,
            customPresets = listOf(custom),
            recentColors = listOf(0xFFABCDEF),
        )
        for ((id, preset) in builtInBubblePresets) {
            val applied = initial.applyPreset(preset)
            assertEquals(id, matchPreset(applied))
            assertNull(matchPreset(applied.copy(assistantFitContent = !applied.assistantFitContent)))
            assertEquals(initial, applied.applyPreset(custom.appearance))
        }
        assertEquals("mine", matchPreset(initial))
    }

    @Test fun `old JSON keeps bubble settings with empty libraries`() {
        assertEquals(ChatBubbleSetting(), JsonInstant.decodeFromString<ChatBubbleSetting>("{}"))
        assertEquals(ChatBubbleSetting(), JsonInstant.decodeFromString<DisplaySetting>("{}").chatBubble)
        val partial = JsonInstant.decodeFromString<DisplaySetting>(
            """{"chatBubble":{"assistantBubbleMode":"never","light":{"user":{"opacity":0.2}}}}"""
        )
        assertEquals(
            ChatBubbleSetting(
                assistantBubbleMode = AssistantBubbleMode.NEVER,
                light = ChatBubbleThemeStyle(user = BubbleRoleStyle(opacity = 0.2f)),
            ),
            partial.chatBubble,
        )
        val role = """{"backgroundColor":4294967295,"opacity":0.5,"borderColor":4278190080,"borderOpacity":0.4,
            "borderWidth":1,"cornerRadius":16,"padding":8,"textColor":4278190080,"textScale":1,"blur":18}"""
        val theme = """{"user":$role,"assistant":$role,"thinking":$role}"""
        val full = JsonInstant.decodeFromString<DisplaySetting>(
            """{"chatBubble":{"assistantBubbleMode":"always","assistantBubbleStyle":"frosted",
                "light":$theme,"dark":$theme,"assistantFitContent":true,"thinkingFollowsAssistant":true,
                "wallpaperPlateMode":"custom","plateColor":4294967295,"plateOpacity":0.6}}"""
        ).chatBubble
        assertTrue(full.customPresets.isEmpty())
        assertTrue(full.recentColors.isEmpty())
        assertEquals(0xFFFFFFFFL, full.light.user.backgroundColor)
        assertEquals(18f, full.dark.assistant.blur)
        assertEquals(AssistantBubbleStyle.FROSTED, full.assistantBubbleStyle)
        assertEquals(WallpaperPlateMode.CUSTOM, full.wallpaperPlateMode)
    }

    @Test fun `saved presets and recent colors round trip`() {
        val setting = edited.copy(customPresets = listOf(custom), recentColors = listOf(0xFFFFFFFF, 0xFF123456))
        assertEquals(setting, JsonInstant.decodeFromString<ChatBubbleSetting>(JsonInstant.encodeToString(setting)))
    }

    @Test fun `recent colors move to front and evict oldest`() {
        var setting = ChatBubbleSetting()
        for (color in 1L..7L) setting = setting.withRecentColor(color)
        assertEquals(listOf(7L, 6L, 5L, 4L, 3L, 2L), setting.recentColors)
        assertEquals(listOf(4L, 7L, 6L, 5L, 3L, 2L), setting.withRecentColor(4L).recentColors)
    }

    @Test fun `hex is strict opaque RGB and HSV preserves all sectors`() {
        assertEquals("#00AB09", formatBubbleHex(0xFF00AB09L))
        assertEquals(0xFF00AB09L, parseBubbleHex("#00ab09"))
        for (invalid in listOf("", "#fff", "112233", "#12345G", "#12345678", "#+12345")) {
            assertNull(parseBubbleHex(invalid))
        }
        for (rgb in listOf("#000000", "#FFFFFF", "#888888", "#F51723", "#FEDC11", "#29AB34",
            "#12CEDF", "#1234AB", "#EC16DA")) {
            val color = requireNotNull(parseBubbleHex(rgb))
            assertEquals(color, bubbleHsv(color).argb())
        }
        assertEquals(0xFFFF0000L, BubbleHsv(360f, 1f, 1f).argb())
        assertEquals(123f, bubbleHsv(0xFF333333L, 123f).hue, 0f)
    }
}
