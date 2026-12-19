package com.clma.app.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupSplashGateTest {
    @Test
    fun onlyFirstFreshRouteInProcessUsesLaunchMotion() {
        val session = StartupSplashSession()
        assertTrue(session.shouldAnimate(restoringActivity = false))
        assertFalse(session.shouldAnimate(restoringActivity = false))
        assertFalse(session.shouldAnimate(restoringActivity = true))
        assertTrue(StartupSplashSession().shouldAnimate(restoringActivity = false))
    }

    @Test
    fun restoredTaskDoesNotReplayLaunchMotionAfterProcessDeath() {
        val session = StartupSplashSession()
        assertFalse(session.shouldAnimate(restoringActivity = true))
        assertFalse(session.shouldAnimate(restoringActivity = false))
    }

    @Test
    fun returnWithoutBundleSkipsMotionEvenBeforeFirstRoute() {
        val history = StartupSplashSession()
        assertFalse(history.shouldAnimate(restoringActivity = false, fromHistory = true))
        assertFalse(history.shouldAnimate(restoringActivity = false))
        val overlay = StartupSplashSession()
        assertFalse(overlay.shouldAnimate(restoringActivity = false, returningFromOverlay = true))
        assertFalse(overlay.shouldAnimate(restoringActivity = false))
    }

    @Test
    fun coldStartupLoadsOnlyTheResolvedAssistantWallpaper() {
        assertFalse(shouldPrepareStartupWallpaper(coldStartup = true, settingsReady = false, conversationReady = false))
        assertFalse(shouldPrepareStartupWallpaper(coldStartup = true, settingsReady = true, conversationReady = false))
        assertFalse(shouldPrepareStartupWallpaper(coldStartup = true, settingsReady = false, conversationReady = true))
        assertTrue(shouldPrepareStartupWallpaper(coldStartup = true, settingsReady = true, conversationReady = true))
        assertTrue(shouldPrepareStartupWallpaper(coldStartup = false, settingsReady = false, conversationReady = false))
    }

    @Test
    fun freshChatWallpaperNeedsSettingsButDoesNotWaitForHistory() {
        assertTrue(shouldPrepareStartupWallpaper(true, true, false, freshLaunch = true))
        assertFalse(shouldPrepareStartupWallpaper(true, false, false, freshLaunch = true))
        assertFalse(shouldPrepareStartupWallpaper(true, true, false, freshLaunch = false))
    }

    @Test
    fun waitsOnlyUntilContentIsReady() {
        val gate = StartupSplashGate(startedAtMs = 100)
        assertTrue(gate.keepOnScreen(116))
        gate.markReady()
        assertFalse(gate.keepOnScreen(117))
    }

    @Test
    fun stopsWaitingEvenWhenContentNeverSignals() {
        val gate = StartupSplashGate(startedAtMs = 100)
        assertTrue(gate.keepOnScreen(699))
        assertFalse(gate.keepOnScreen(700))
        assertFalse(gate.keepOnScreen(2000))
    }

    @Test
    fun startupMayWaitForLocalPhotoFormatsButNeverNetwork() {
        listOf("/data/user/0/app/bg.jpg", "file:///wallpaper.jpg", "content://picker/image",
            "android.resource://com.clma.app/100").forEach { assertTrue(isLocalStartupWallpaper(it)) }
        listOf("https://wallpaper.test/image", "http://wallpaper.test/image", "not-a-path")
            .forEach { assertFalse(isLocalStartupWallpaper(it)) }
    }

    @Test
    fun verifiedHistoryWallpaperCanPrepareBeforeMessageHydration() {
        assertTrue(shouldPrepareStartupWallpaper(true, true, false, wallpaperOwnerVerified = true))
        assertFalse(shouldPrepareStartupWallpaper(true, false, false, wallpaperOwnerVerified = true))
        assertFalse(shouldPrepareStartupWallpaper(true, true, false, wallpaperOwnerVerified = false))
    }

}
