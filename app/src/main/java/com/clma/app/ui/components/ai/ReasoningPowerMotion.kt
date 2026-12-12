package com.clma.app.ui.components.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Wait for the IME's final inset, then let one complete frame update composer coordinates. */
internal suspend fun awaitReasoningComposerAfterIme(
    imeActive: Flow<Boolean>,
    currentlyActive: () -> Boolean,
    nextFrame: suspend () -> Unit,
): Boolean = withTimeoutOrNull(1_500) {
    do {
        imeActive.first { !it }
        nextFrame()
        nextFrame()
        // The keyboard can be reopened during the hand-off. Never mount on a moving anchor.
    } while (currentlyActive())
    true
} ?: false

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
