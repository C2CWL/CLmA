package com.clma.app.ui.theme

/** A cold-start-only deadline; callers never wait on network or a failed/missing asset. */
internal class StartupSplashGate(private val startedAtMs: Long) {
    private var ready = false

    fun keepOnScreen(nowMs: Long): Boolean = !ready && nowMs - startedAtMs < MAX_WAIT_MS

    fun markReady() {
        ready = true
    }

    internal companion object {
        const val MAX_WAIT_MS = 1_000L
    }
}

internal fun isLocalStartupWallpaper(model: String): Boolean =
    model.startsWith("/") || model.startsWith("file:", ignoreCase = true) ||
        model.startsWith("content:", ignoreCase = true) ||
        model.startsWith("android.resource:", ignoreCase = true)

/** Only the startup handoff needs to avoid work for a transient assistant binding. */
internal fun shouldPrepareStartupWallpaper(
    coldStartup: Boolean,
    settingsReady: Boolean,
    conversationReady: Boolean,
): Boolean = !coldStartup || (settingsReady && conversationReady)
