package com.clma.app.ui.components.ai

/** Collapse the edge padding symmetrically when the popup barely fits. */
internal fun fitPowerPopupAxis(target: Int, window: Int, content: Int, inset: Int): Int {
    val space = (window - content).coerceAtLeast(0)
    val pad = inset.coerceIn(0, space / 2)
    return target.coerceIn(pad, space - pad)
}
