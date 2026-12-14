package com.clma.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayRefreshRateTest {
    private val modes = listOf(
        RefreshMode(1, 1080, 2400, 60f),
        RefreshMode(2, 1080, 2400, 120f),
        RefreshMode(3, 1080, 2400, 90f),
        RefreshMode(4, 1440, 2400, 144f),
        RefreshMode(5, 1080, 2160, 165f),
    )

    @Test fun `selects highest refresh rate at the current resolution`() {
        assertEquals(2, highestRefreshModeId(modes, 1080, 2400))
    }

    @Test fun `returns null when no resolution matches`() {
        assertNull(highestRefreshModeId(modes, 720, 1600))
    }

    @Test fun `power saving selects the lowest standard refresh rate at the current resolution`() {
        assertEquals(1, lowestStandardRefreshModeId(modes, 1080, 2400))
    }

    @Test fun `power saving skips modes below the standard rate`() {
        val withLow = modes + RefreshMode(9, 1080, 2400, 30f)
        assertEquals(1, lowestStandardRefreshModeId(withLow, 1080, 2400))
    }

    @Test fun `power saving returns null when no resolution matches`() {
        assertNull(lowestStandardRefreshModeId(modes, 720, 1600))
    }
}
