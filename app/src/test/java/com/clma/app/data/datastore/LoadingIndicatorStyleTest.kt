package com.clma.app.data.datastore

import com.clma.app.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadingIndicatorStyleTest {

    @Test
    fun `unset style resolves to the app icon whatever the legacy switch says`() {
        assertEquals(LoadingIndicatorStyle.APP_ICON, resolveLoadingIndicatorStyle(null, useAppIconStyle = true))
        assertEquals(LoadingIndicatorStyle.APP_ICON, resolveLoadingIndicatorStyle(null, useAppIconStyle = false))
    }

    @Test
    fun `picked style wins over the legacy switch`() {
        for (flag in listOf(true, false)) {
            for (style in LoadingIndicatorStyle.entries) {
                assertEquals(style, resolveLoadingIndicatorStyle(style, flag))
            }
        }
    }

    @Test
    fun `fresh settings show the app icon`() {
        assertEquals(LoadingIndicatorStyle.APP_ICON, DisplaySetting().effectiveLoadingIndicatorStyle)
    }

    @Test
    fun `picking keeps the legacy switch in step`() {
        val off = DisplaySetting(useAppIconStyleLoadingIndicator = false)
        assertTrue(off.withLoadingIndicatorStyle(LoadingIndicatorStyle.APP_ICON).useAppIconStyleLoadingIndicator)
        // New styles have no legacy equivalent: the switch is left as it was.
        for (style in LoadingIndicatorStyle.entries.filter { it != LoadingIndicatorStyle.APP_ICON }) {
            assertFalse(off.withLoadingIndicatorStyle(style).useAppIconStyleLoadingIndicator)
            assertTrue(DisplaySetting().withLoadingIndicatorStyle(style).useAppIconStyleLoadingIndicator)
            assertEquals(style, off.withLoadingIndicatorStyle(style).effectiveLoadingIndicatorStyle)
        }
    }

    @Test
    fun `every style survives a save and load`() {
        for (style in LoadingIndicatorStyle.entries) {
            val json = JsonInstant.encodeToString(DisplaySetting().withLoadingIndicatorStyle(style))
            val decoded = JsonInstant.decodeFromString<DisplaySetting>(json)
            assertEquals(style, decoded.loadingIndicatorStyle)
        }
    }

    @Test
    fun `new loading styles have stable saved keys`() {
        assertEquals(LoadingIndicatorStyle.ARC_MEET, LoadingIndicatorStyle.fromSerialName("arc_meet"))
        assertEquals(LoadingIndicatorStyle.GLINT_SWEEP, LoadingIndicatorStyle.fromSerialName("glint_sweep"))
        assertEquals(
            LoadingIndicatorStyle.entries.size,
            LoadingIndicatorStyle.entries.map { it.serialName }.toSet().size,
        )
    }

    @Test
    fun `removed and unknown saved styles fall back to the app icon`() {
        for (name in listOf("default", "shimmer", "sparkle", "claude", "breathing_orb", "paper_fold", "origami", "something_new")) {
            val decoded = JsonInstant.decodeFromString<DisplaySetting>(
                """{"loadingIndicatorStyle":"$name","useAppIconStyleLoadingIndicator":false,"userNickname":"keep me"}"""
            )
            assertEquals(LoadingIndicatorStyle.APP_ICON, decoded.loadingIndicatorStyle)
            assertEquals(LoadingIndicatorStyle.APP_ICON, decoded.effectiveLoadingIndicatorStyle)
            // The rest of the display setting is not thrown away.
            assertEquals("keep me", decoded.userNickname)
        }
    }

    @Test
    fun `chat size and alignment are independent and persist`() {
        val defaults = DisplaySetting()
        assertEquals(100, defaults.loadingIndicatorSizePercent)
        assertFalse(defaults.loadingIndicatorCentered)
        assertEquals(28f, chatLoadingIndicatorSizeDp(LoadingIndicatorStyle.APP_ICON, 100), 0f)
        assertEquals(20f, chatLoadingIndicatorSizeDp(LoadingIndicatorStyle.ARC_MEET, 100), 0f)
        assertEquals(14f, chatLoadingIndicatorSizeDp(LoadingIndicatorStyle.ARC_MEET, -9), 0f)
        assertEquals(30f, chatLoadingIndicatorSizeDp(LoadingIndicatorStyle.ARC_MEET, 999), 0f)
        val chosen = defaults.withLoadingIndicatorStyle(LoadingIndicatorStyle.GLINT_SWEEP)
            .copy(loadingIndicatorSizePercent = 125, loadingIndicatorCentered = true)
        val restored = JsonInstant.decodeFromString<DisplaySetting>(JsonInstant.encodeToString(chosen))
        assertEquals(LoadingIndicatorStyle.GLINT_SWEEP, restored.effectiveLoadingIndicatorStyle)
        assertEquals(125, restored.loadingIndicatorSizePercent)
        assertTrue(restored.loadingIndicatorCentered)
    }

    @Test
    fun `missing or null saved style also shows the app icon`() {
        val missing = JsonInstant.decodeFromString<DisplaySetting>("""{"useAppIconStyleLoadingIndicator":false}""")
        assertEquals(LoadingIndicatorStyle.APP_ICON, missing.effectiveLoadingIndicatorStyle)
        val explicitNull = JsonInstant.decodeFromString<DisplaySetting>("""{"loadingIndicatorStyle":null}""")
        assertEquals(LoadingIndicatorStyle.APP_ICON, explicitNull.effectiveLoadingIndicatorStyle)
    }
}
