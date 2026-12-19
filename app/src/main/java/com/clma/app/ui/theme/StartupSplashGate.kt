package com.clma.app.ui.theme

/** Lives with the app process, not with any one RouteActivity. Called on the main thread. */
internal class StartupSplashSession {
    private var hasCreatedRoute = false

    fun shouldAnimate(
        restoringActivity: Boolean,
        fromHistory: Boolean = false,
        returningFromOverlay: Boolean = false,
    ): Boolean {
        // An Activity can be created without a Bundle while its process and floating window
        // are still alive. Conversely, a restored task should not replay the full launch.
        val firstFreshRoute = !hasCreatedRoute && !restoringActivity && !fromHistory && !returningFromOverlay
        hasCreatedRoute = true
        return firstFreshRoute
    }
}

/** A cold-start-only deadline; callers never wait on network or a failed/missing asset. */
internal class StartupSplashGate(private val startedAtMs: Long) {
    private var ready = false

    fun keepOnScreen(nowMs: Long): Boolean = !ready && nowMs - startedAtMs < MAX_WAIT_MS

    fun markReady() {
        ready = true
    }

    internal companion object {
        const val MAX_WAIT_MS = 600L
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
    freshLaunch: Boolean = false,
    wallpaperOwnerVerified: Boolean = false,
): Boolean = if (freshLaunch) settingsReady else !coldStartup || (settingsReady && (conversationReady || wallpaperOwnerVerified))
