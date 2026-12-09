package com.clma.app.data.datastore

import com.clma.app.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Test

/** Input-bar model logo size: default 26dp, range 12..48dp, old settings read back as 26. */
class InputModelIconSizeTest {

    @Test
    fun `default is 26dp`() {
        assertEquals(26, DEFAULT_INPUT_MODEL_ICON_SIZE_DP)
        assertEquals(26, DisplaySetting().inputModelIconSizeDp)
    }

    @Test
    fun `stored settings without the key read back as 26dp`() {
        val legacy = """{"showUserAvatar":false,"showTokenUsage":true}"""
        assertEquals(26, JsonInstant.decodeFromString<DisplaySetting>(legacy).inputModelIconSizeDp)
    }

    @Test
    fun `custom value round-trips`() {
        val json = JsonInstant.encodeToString(DisplaySetting(inputModelIconSizeDp = 40))
        assertEquals(40, JsonInstant.decodeFromString<DisplaySetting>(json).inputModelIconSizeDp)
    }

    @Test
    fun `out of range values are clamped to 12 and 48`() {
        assertEquals(12, clampInputModelIconSizeDp(0))
        assertEquals(12, clampInputModelIconSizeDp(-5))
        assertEquals(12, clampInputModelIconSizeDp(11))
        assertEquals(12, clampInputModelIconSizeDp(12))
        assertEquals(26, clampInputModelIconSizeDp(26))
        assertEquals(48, clampInputModelIconSizeDp(48))
        assertEquals(48, clampInputModelIconSizeDp(49))
        assertEquals(48, clampInputModelIconSizeDp(500))
    }

    @Test
    fun `slider and typed float values are rounded then clamped`() {
        assertEquals(27, clampInputModelIconSizeDp(26.6f))
        assertEquals(12, clampInputModelIconSizeDp(3.2f))
        assertEquals(48, clampInputModelIconSizeDp(80.4f))
        assertEquals(26, clampInputModelIconSizeDp(Float.NaN))
    }
}
