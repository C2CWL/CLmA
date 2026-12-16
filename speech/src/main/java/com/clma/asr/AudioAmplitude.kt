package com.clma.asr

import kotlin.math.log10
import kotlin.math.sqrt

private const val LEVEL_HISTORY = 32
private const val FLOOR_DB = -60f

/**
 * Loudness of the first [readBytes] bytes of 16-bit little-endian PCM, mapped from -60 dBFS..0 dBFS
 * onto 0..1 (clamped). Silence, or no complete sample, gives 0.
 */
fun calculateRmsAmplitude(buffer: ByteArray, readBytes: Int): Float {
    val samples = readBytes / 2
    if (samples == 0) return 0f
    var energy = 0.0
    for (i in 0 until samples) {
        val lo = buffer[2 * i].toInt() and 0xFF
        val hi = buffer[2 * i + 1].toInt()
        val sample = ((hi shl 8) or lo).toShort().toDouble()
        energy += sample * sample
    }
    val level = (sqrt(energy / samples) / Short.MAX_VALUE).toFloat()
    if (level < 1e-6f) return 0f
    return ((20f * log10(level) - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f)
}

/** Appends a level, keeping only the most recent 32 values. */
fun List<Float>.appendAmplitude(amplitude: Float): List<Float> = (this + amplitude).takeLast(LEVEL_HISTORY)
