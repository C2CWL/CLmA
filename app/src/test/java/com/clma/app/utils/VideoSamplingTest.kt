package com.clma.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSamplingTest {
    private fun sample(index: Int, shade: Int) =
        VideoSampling.Sample(index.toLong(), IntArray(4) { shade * 0x010101 })

    @Test
    fun `stationary and recurring scenes suppress duplicate frames`() {
        assertEquals(listOf(0L), VideoSampling.select(List(30) { sample(it, 100) }, 12))
        val alternating = List(30) { sample(it, if (it % 2 == 0) 20 else 200) }
        val frames = VideoSampling.select(alternating, 8)
        assertEquals(2, frames.size)
        assertEquals(0L, frames.first())
        assertTrue(frames.last() % 2 == 1L)
    }

    @Test
    fun `threshold controls whether a cut outranks temporal coverage`() {
        val samples = listOf(0, 20, 20, 20, 21, 22, 23, 24).mapIndexed(::sample)
        assertEquals(listOf(0L, 1L), VideoSampling.select(samples, 2, sceneThreshold = 12))
        assertEquals(listOf(0L, 7L), VideoSampling.select(samples, 2, sceneThreshold = 30))
        assertEquals(listOf(0L), VideoSampling.select(samples, 5, similarityThreshold = 24))
    }

    @Test
    fun `different scenes respect the frame cap and remain in time order`() {
        val samples = List(26) { sample(it, it * 10) }
        val frames = VideoSampling.select(samples, 8)
        assertEquals(8, frames.size)
        assertEquals(frames.sorted().distinct(), frames)
        assertEquals(emptyList<Long>(), VideoSampling.select(samples, 0))
    }

    @Test
    fun `long timelines retain first and last windows without overlapping`() {
        assertEquals(listOf(5L..19L, 47L..61L, 90L..104L), VideoSampling.segments(5, 105, 15, 3))
        assertEquals(listOf(5L..19L, 20L..34L, 35L..36L), VideoSampling.segments(5, 37, 15, 3))
        assertEquals(listOf(0L..14L), VideoSampling.segments(0, 100, 15, 1))
        assertTrue(VideoSampling.segments(5, 5, 15, 3).isEmpty())
    }

    @Test
    fun `time ranges and duration budget are bounded`() {
        assertEquals(listOf(3, 5, 8, 12), listOf(500L, 4_000L, 30_000L, 1_000_000L).map(VideoSampling::overviewCount))
        assertEquals(
            listOf(1_000_000L, 1_500_000L, 2_000_000L),
            VideoSampling.times(VideoSampling.detailRange(1.0, 2.0)!!, 3),
        )
        assertEquals(listOf(10L), VideoSampling.times(10L..10L, 6))
        assertNull(VideoSampling.detailRange(0.0, Double.POSITIVE_INFINITY))
        assertNull(VideoSampling.detailRange(Double.NaN, 10.0))
        assertNull(VideoSampling.detailRange(5.0, 5.0))
        assertNull(VideoSampling.detailRange(-1.0, 1.0))
        assertNull(VideoSampling.detailRange(5.0, 66.0))
    }

    @Test
    fun `timestamps keep hours and zero padded milliseconds`() {
        assertEquals("00:00:00.000", VideoSampling.timestamp(0))
        assertEquals("01:02:03.004", VideoSampling.timestamp(3_723_004_999))
        assertEquals("100:00:00.000", VideoSampling.timestamp(360_000_000_000))
    }
}
