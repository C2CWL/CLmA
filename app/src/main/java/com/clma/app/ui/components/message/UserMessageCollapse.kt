package com.clma.app.ui.components.message

internal object UserMessageCollapse {
    const val LIMIT_DP = 180
    private const val CHARACTER_THRESHOLD = 240
    private const val BREAK_THRESHOLD = 8

    data class Layout(val heightPx: Int, val showToggle: Boolean)

    fun likelyOverflows(text: String): Boolean =
        text.length >= CHARACTER_THRESHOLD || text.count { it == '\n' } >= BREAK_THRESHOLD

    fun layout(fullHeightPx: Int, limitPx: Int, expanded: Boolean): Layout {
        val height = fullHeightPx.coerceAtLeast(0)
        val overflow = limitPx in 1 until height
        return Layout(if (overflow && !expanded) limitPx else height, overflow)
    }
}
