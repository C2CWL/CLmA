package com.clma.app.utils

import kotlin.math.ceil
import kotlin.math.floor

/** Normalized displayed-frame coordinates, with a top-left origin. */
data class VideoFrameRegion(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    init {
        require(left in 0.0..1.0 && top in 0.0..1.0 && right in 0.0..1.0 && bottom in 0.0..1.0)
        require(left < right && top < bottom)
    }

    internal data class Pixels(val x: Int, val y: Int, val width: Int, val height: Int)

    /** Round inward: results must not include pixels outside the requested rectangle. */
    internal fun pixels(width: Int, height: Int): Pixels? {
        if (width <= 0 || height <= 0) return null
        val x = ceil(left * width).toInt()
        val y = ceil(top * height).toInt()
        val endX = floor(right * width).toInt()
        val endY = floor(bottom * height).toInt()
        return if (endX > x && endY > y) Pixels(x, y, endX - x, endY - y) else null
    }
}
