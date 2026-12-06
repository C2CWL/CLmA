package com.clma.app.ui.components.ai

internal fun reasoningStepAt(x: Float, width: Float, count: Int, rtl: Boolean): Int? {
    if (count < 2 || !x.isFinite() || !width.isFinite() || width <= 0f || x < 0f || x > width) return null
    val position = (x / width * count).toInt().coerceAtMost(count - 1)
    return if (rtl) count - 1 - position else position
}

/** Select only inside the visible rail/labels or the separate send-only target. */
internal fun reasoningSendRailTarget(
    x: Float, y: Float, width: Int, height: Int, header: Int, railEnd: Int,
    sideInset: Int, levels: Int, rtl: Boolean,
): Int? {
    if (!x.isFinite() || !y.isFinite() || levels < 2 || x < 0 || x >= width || y < header || y >= height) return null
    if (y >= railEnd) return levels
    return reasoningStepAt(x - sideInset, (width - sideInset * 2).toFloat(), levels, rtl)
}
