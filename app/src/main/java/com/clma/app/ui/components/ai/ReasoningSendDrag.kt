package com.clma.app.ui.components.ai

/** Map the original pointer's window coordinates onto the visible popup rows. */
internal fun reasoningSendTarget(
    x: Float,
    y: Float,
    left: Int,
    top: Int,
    width: Int,
    height: Int,
    rows: Int,
): Int? {
    if (width <= 0 || height <= 0 || rows <= 0) return null
    if (x < left || x >= left + width || y < top || y >= top + height) return null
    return (((y - top) * rows) / height).toInt().takeIf { it in 0 until rows }
}
