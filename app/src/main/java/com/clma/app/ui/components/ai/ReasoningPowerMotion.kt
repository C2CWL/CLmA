package com.clma.app.ui.components.ai

import kotlin.math.sin

internal const val POWER_INTRO_DURATION_MS = 1_800L
internal const val POWER_DRIFT_START_MS = 2_400L

/** Collapse the edge padding symmetrically when the popup barely fits. */
internal fun fitPowerPopupAxis(target: Int, window: Int, content: Int, inset: Int): Int {
    val space = (window - content).coerceAtLeast(0)
    val pad = inset.coerceIn(0, space / 2)
    return target.coerceIn(pad, space - pad)
}

internal fun powerSweep(elapsedMs: Long): Float? =
    if (elapsedMs in 0..POWER_INTRO_DURATION_MS) {
        val linear = elapsedMs.toFloat() / POWER_INTRO_DURATION_MS
        1.28f - (linear * (2f - linear)) * 1.64f
    } else null

internal fun powerInkOpacity(elapsedMs: Long): Float = when {
    elapsedMs < 70L || elapsedMs >= 500L -> 0f
    elapsedMs <= 170L -> .68f * ((elapsedMs - 70L) / 100f)
    else -> .68f * ((500L - elapsedMs) / 330f)
}

internal fun powerAurora(elapsedMs: Long, phase: Float): Float =
    if (elapsedMs <= POWER_DRIFT_START_MS) 0f else {
        val time = (elapsedMs - POWER_DRIFT_START_MS) / 1_000f
        sin(time * .42f + phase) * (time / 1.2f).coerceIn(0f, 1f)
    }
