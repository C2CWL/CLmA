package com.clma.app.ui.pages.setting

import kotlin.math.roundToInt

internal fun formatBubbleHex(color: Long) = "#%06X".format(color and 0xFFFFFFL)

private val hexPattern = Regex("#[0-9a-fA-F]{6}")

internal fun parseBubbleHex(text: String): Long? {
    if (!text.matches(hexPattern)) return null
    return 0xFF000000L or text.substring(1).toLong(16)
}

// Hue in degrees, saturation and value in [0, 1]. Keep hue when crossing gray.
internal data class BubbleHsv(val hue: Float, val saturation: Float, val value: Float) {
    fun argb(): Long {
        val sector = hue / 60f
        val chroma = value * saturation
        val low = value - chroma
        val rising = low + chroma * (sector - sector.toInt())
        val falling = value - chroma * (sector - sector.toInt())
        fun rgb(r: Float, g: Float, b: Float): Long {
            fun byte(x: Float) = (x * 255).roundToInt().coerceIn(0, 255).toLong()
            return 0xFF000000L or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
        }
        return when (sector.toInt() % 6) {
            0 -> rgb(value, rising, low)
            1 -> rgb(falling, value, low)
            2 -> rgb(low, value, rising)
            3 -> rgb(low, falling, value)
            4 -> rgb(rising, low, value)
            else -> rgb(value, low, falling)
        }
    }
}

internal fun bubbleHsv(color: Long, previousHue: Float = 0f): BubbleHsv {
    fun channel(shift: Int) = ((color shr shift) and 255L) / 255f
    val r = channel(16)
    val g = channel(8)
    val b = channel(0)
    val value = maxOf(r, g, b)
    val delta = value - minOf(r, g, b)
    if (delta == 0f) return BubbleHsv(previousHue, 0f, value)
    val sector = when (value) {
        r -> (g - b) / delta
        g -> (b - r) / delta + 2f
        else -> (r - g) / delta + 4f
    }
    return BubbleHsv((sector * 60f + 360f) % 360f, delta / value, value)
}
