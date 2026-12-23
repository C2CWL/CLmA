package com.clma.app.data.datastore

import com.clma.app.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 侧边栏样式默认是「助手卡片」，旧设置读回也是它；切到「助手导轨」能存能读。 */
class DisplaySettingDrawerStyleTest {

    @Test
    fun `drawer style defaults to card`() {
        assertEquals(DrawerStyle.CARD, DisplaySetting().drawerStyle)
    }

    @Test
    fun `stored settings without the key read back as card`() {
        val decoded = JsonInstant.decodeFromString<DisplaySetting>("""{"cleanLayout":true}""")
        assertEquals(DrawerStyle.CARD, decoded.drawerStyle)
    }

    @Test
    fun `rail round-trips`() {
        val json = JsonInstant.encodeToString(DisplaySetting(drawerStyle = DrawerStyle.RAIL))
        assertTrue(json.contains("\"drawerStyle\":\"rail\""))
        assertEquals(DrawerStyle.RAIL, JsonInstant.decodeFromString<DisplaySetting>(json).drawerStyle)
    }

    @Test
    fun `legacy settings are the first slot and new slots copy only drawer settings`() {
        val legacy = JsonInstant.decodeFromString<DisplaySetting>(
            """{"drawerStyle":"rail","drawerCapsules":false,"drawerOpeningMode":"push"}""",
        )
        assertEquals(1, legacy.drawerSlot)
        val second = legacy.selectDrawerSlot(2)
        assertEquals(DrawerStyle.RAIL, second.drawerStyle)
        assertEquals(false, second.drawerCapsules)
        assertEquals(DrawerOpeningMode.PUSH, second.drawerOpeningMode)
        assertEquals(DrawerAppearance(), second.drawerAppearance)
    }

    @Test
    fun `profiles retain independent choices across storage and switches`() {
        val first = DisplaySetting(drawerStyle = DrawerStyle.RAIL)
        val second = first.selectDrawerSlot(2).copy(
            drawerStyle = DrawerStyle.COMPACT,
            drawerOpeningMode = DrawerOpeningMode.PUSH,
            drawerAppearance = DrawerAppearance(0.9f, showModel = false, showTime = false, twoLineTitles = true),
        )
        val third = second.selectDrawerSlot(3).copy(
            drawerStyle = DrawerStyle.DOCK,
            drawerAppearance = DrawerAppearance(opacity = 1f),
            drawerCapsules = false,
            userNickname = "Updated",
        )
        val json = JsonInstant.encodeToString(third)
        val restored = JsonInstant.decodeFromString<DisplaySetting>(json)
        assertEquals(third, restored)
        val back = restored.selectDrawerSlot(1)
        assertEquals(first.drawerStyle, back.drawerStyle)
        assertEquals(first.drawerAppearance, back.drawerAppearance)
        assertEquals(first.drawerOpeningMode, back.drawerOpeningMode)
        assertEquals(first.drawerCapsules, back.drawerCapsules)
        assertEquals("Updated", back.userNickname)
        val again = back.selectDrawerSlot(2)
        assertEquals(second.drawerStyle, again.drawerStyle)
        assertEquals(second.drawerAppearance, again.drawerAppearance)
        assertEquals(second.drawerOpeningMode, again.drawerOpeningMode)
        assertEquals(third, again.selectDrawerSlot(3))
    }
}
