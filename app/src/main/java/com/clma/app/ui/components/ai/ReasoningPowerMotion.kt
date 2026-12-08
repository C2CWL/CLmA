package com.clma.app.ui.components.ai

/** Collapse the edge padding symmetrically when the popup barely fits. */
internal fun fitPowerPopupAxis(target: Int, window: Int, content: Int, inset: Int): Int {
    val space = (window - content).coerceAtLeast(0)
    val pad = inset.coerceIn(0, space / 2)
    return target.coerceIn(pad, space - pad)
}

/** Prefer the actual composer's top over the inner button when the input expands. */
internal fun reasoningFocusPopupY(
    composerTop: Int?,
    buttonTop: Int,
    window: Int,
    content: Int,
    gap: Int,
    inset: Int,
): Int {
    val top = composerTop?.takeIf { it in 0..window } ?: buttonTop
    return fitPowerPopupAxis(top - content - gap, window, content, inset)
}

internal fun reasoningDragPosition(x: Float, width: Float, count: Int, rtl: Boolean): Float? {
    if (!x.isFinite() || !width.isFinite() || width <= 0f || count < 2) return null
    val fraction = (x / width).coerceIn(0f, 1f)
    return ((if (rtl) 1f - fraction else fraction) * count - .5f)
        .coerceIn(0f, (count - 1).toFloat())
}
