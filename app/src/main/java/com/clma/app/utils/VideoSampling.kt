package com.clma.app.utils

import java.util.Locale
import kotlin.math.abs

internal object VideoSampling {
    const val MAX_FRAMES = 12
    const val DETAIL_FRAMES = 6
    const val MAX_DETAIL_FRAMES = 8

    data class Sample(val timeUs: Long, val colors: IntArray)

    fun overviewCount(durationMs: Long): Int = when {
        durationMs <= 3_000 -> 3
        durationMs <= 15_000 -> 5
        durationMs <= 60_000 -> 8
        else -> MAX_FRAMES
    }

    fun detailRange(start: Double, end: Double): LongRange? {
        if (!start.isFinite() || !end.isFinite() || start < 0 || end <= start ||
            end - start > 60 || end > Long.MAX_VALUE / 1_000_000.0
        ) return null
        val first = (start * 1_000_000).toLong()
        val last = (end * 1_000_000).toLong()
        return (first..last).takeIf { last > first }
    }

    fun times(range: LongRange, count: Int): List<Long> = when {
        range.isEmpty() || count <= 0 -> emptyList()
        count == 1 -> listOf(range.first)
        else -> List(count) { index ->
            range.first + ((range.last - range.first) * (index.toDouble() / (count - 1))).toLong()
        }.distinct()
    }

    /** Half-open windows. Sample evenly across long videos when the budget cannot cover them. */
    fun segments(startUs: Long, endUs: Long, windowUs: Long, limit: Int): List<LongRange> {
        if (startUs < 0 || endUs <= startUs || windowUs <= 0 || limit <= 0) return emptyList()
        val duration = endUs - startUs
        val needed = 1 + (duration - 1) / windowUs
        val count = minOf(needed, limit.toLong()).toInt()
        if (needed <= limit) {
            return List(count) { index ->
                val start = startUs + index * windowUs
                start until (start + minOf(windowUs, endUs - start))
            }
        }
        val lastStart = endUs - minOf(windowUs, duration)
        return times(startUs..lastStart, count).map { start ->
            start until (start + minOf(windowUs, endUs - start))
        }
    }

    fun timestamp(timeUs: Long): String {
        val ms = timeUs / 1_000
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1_000 % 60, ms % 1_000)
    }

    private fun channelDifference(a: Int, b: Int, shift: Int): Int =
        abs(((a shr shift) and 255) - ((b shr shift) and 255))

    private fun difference(a: Sample, b: Sample): Double = a.colors.indices.sumOf { index ->
        val first = a.colors[index]
        val second = b.colors[index]
        channelDifference(first, second, 0) + channelDifference(first, second, 8) + channelDifference(first, second, 16)
    }.toDouble() / (a.colors.size * 3)

    /** Prefer cuts and temporal coverage, then suppress visually similar stills. */
    fun select(
        samples: List<Sample>,
        limit: Int,
        sceneThreshold: Int = 12,
        similarityThreshold: Int = 4,
    ): List<Long> {
        if (samples.isEmpty() || limit <= 0) return emptyList()
        val changes = samples.zipWithNext { previous, next -> difference(previous, next) }
        val selected = mutableListOf(0)
        val candidates = samples.indices.drop(1).toMutableList()
        while (selected.size < limit && candidates.isNotEmpty()) {
            candidates.removeAll { candidate -> difference(samples[candidate], samples[selected.last()]) <= similarityThreshold }
            val next = candidates.maxByOrNull { index ->
                val distance = selected.minOf { abs(it - index) }
                val change = changes[index - 1]
                val sceneBonus = if (change >= sceneThreshold) 1.0 else 0.0
                distance.toDouble() / samples.size + sceneBonus + change / 255.0
            } ?: break
            candidates.remove(next)
            selected += next
        }
        return selected.sorted().map { samples[it].timeUs }
    }
}
