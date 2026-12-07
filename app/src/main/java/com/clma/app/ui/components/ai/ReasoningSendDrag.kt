package com.clma.app.ui.components.ai

internal fun reasoningStepAt(x: Float, width: Float, count: Int, rtl: Boolean): Int? {
    if (count < 2 || !x.isFinite() || !width.isFinite() || width <= 0f || x < 0f || x > width) return null
    val position = (x / width * count).toInt().coerceAtMost(count - 1)
    return if (rtl) count - 1 - position else position
}

/**
 * Row under the original pointer. The final row (index [levels]) is cancel,
 * never a reasoning level. Outside the visible control is also a no-op.
 */
internal fun reasoningSendVerticalTarget(
    x: Float,
    y: Float,
    width: Int,
    height: Int,
    levels: Int,
): Int? {
    if (!x.isFinite() || !y.isFinite() || levels < 2 || x < 0 || x >= width || y < 0 || y >= height) return null
    return (y.toDouble() * (levels + 1) / height).toInt()
}
