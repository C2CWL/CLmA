package com.clma.app.ui.pages.chat

internal enum class AutoFollowAction {
    NONE, PAUSE, RESUME, FOLLOW,
}

internal data class AutoFollowSample(
    val scrolling: Boolean,
    val canScrollForward: Boolean,
    val itemCount: Int,
    val loading: Boolean,
)

internal fun autoFollowAction(sample: AutoFollowSample, following: Boolean): AutoFollowAction {
    // A drag can begin at the end, before the list reports any displacement.
    if (sample.scrolling) return AutoFollowAction.PAUSE

    val atMeasuredEnd = !sample.canScrollForward && sample.itemCount > 0
    if (atMeasuredEnd) return AutoFollowAction.RESUME

    return if (following && sample.loading) AutoFollowAction.FOLLOW else AutoFollowAction.NONE
}

internal fun followScrollDelayMs(
    now: Long,
    lastFollowAt: Long?,
    minIntervalMs: Long = 100,
): Long {
    val elapsed = now - (lastFollowAt ?: return 0L)
    return maxOf(0L, minIntervalMs - elapsed)
}
