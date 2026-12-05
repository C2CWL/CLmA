package com.clma.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class VideoFrameRegionTest {
    @Test
    fun validatesNormalizationAndOrder() {
        assertThrows(IllegalArgumentException::class.java) { VideoFrameRegion(Double.NaN, 0.0, 1.0, 1.0) }
        assertThrows(IllegalArgumentException::class.java) { VideoFrameRegion(0.0, 0.0, Double.POSITIVE_INFINITY, 1.0) }
        assertThrows(IllegalArgumentException::class.java) { VideoFrameRegion(-0.1, 0.0, 1.0, 1.0) }
        assertThrows(IllegalArgumentException::class.java) { VideoFrameRegion(0.0, 0.8, 1.0, 0.2) }
        assertThrows(IllegalArgumentException::class.java) { VideoFrameRegion(0.5, 0.0, 0.5, 1.0) }
    }

    @Test
    fun roundsInwardAndPreservesFullFrame() {
        val whole = VideoFrameRegion(0.0, 0.0, 1.0, 1.0)
        assertEquals(VideoFrameRegion.Pixels(0, 0, 3840, 2160), whole.pixels(3840, 2160))
        val crop = VideoFrameRegion(0.125, 0.25, 0.875, 0.75)
        assertEquals(VideoFrameRegion.Pixels(2, 2, 7, 3), crop.pixels(11, 7))
    }

    @Test
    fun rejectsSubpixelOrMissingDimensions() {
        val crop = VideoFrameRegion(0.125, 0.125, 0.1875, 0.1875)
        assertNull(crop.pixels(10, 10))
        assertNull(crop.pixels(0, 10))
    }
}
