package com.clma.app.data.datastore

import com.clma.app.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplaySettingDrawerOpeningModeTest {
    @Test
    fun `new and legacy settings keep overlay`() {
        assertEquals(DrawerOpeningMode.OVERLAY, DisplaySetting().drawerOpeningMode)
        val legacy = JsonInstant.decodeFromString<DisplaySetting>("""{"drawerStyle":"rail"}""")
        assertEquals(DrawerOpeningMode.OVERLAY, legacy.drawerOpeningMode)
        assertEquals(DrawerStyle.RAIL, legacy.drawerStyle)
    }

    @Test
    fun `push round-trips independently of sidebar appearance`() {
        val json = JsonInstant.encodeToString(
            DisplaySetting(drawerStyle = DrawerStyle.RAIL, drawerOpeningMode = DrawerOpeningMode.PUSH),
        )
        assertTrue(json.contains("\"drawerOpeningMode\":\"push\""))
        val restored = JsonInstant.decodeFromString<DisplaySetting>(json)
        assertEquals(DrawerOpeningMode.PUSH, restored.drawerOpeningMode)
        assertEquals(DrawerStyle.RAIL, restored.drawerStyle)
    }
}
