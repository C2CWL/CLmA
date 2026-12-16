package com.clma.app.ui.pages.stats

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

fun formatCompactTokens(count: Long): String = compact(count, largePrecision = 2)

fun formatCompactCount(count: Long): String = compact(count, largePrecision = 1)

fun formatTokenRate(rate: Double): String = String.format(Locale.ROOT, "%.1f", rate)

private enum class Magnitude(val scale: Double) {
    K(1e3), M(1e6), B(1e9), T(1e12)
}

private fun compact(count: Long, largePrecision: Int): String {
    if (count < 1000L) return count.toString()

    val limit = BigDecimal.valueOf(1000L)
    val magnitude = Magnitude.entries.first { unit ->
        val precision = if (unit == Magnitude.K) 1 else largePrecision
        unit == Magnitude.T ||
            BigDecimal.valueOf(count / unit.scale).setScale(precision, RoundingMode.HALF_UP) < limit
    }
    val pattern = if (magnitude == Magnitude.K || largePrecision == 1) "%.1f%s" else "%.2f%s"
    return String.format(Locale.ROOT, pattern, count / magnitude.scale, magnitude.name)
}
