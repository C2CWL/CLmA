package com.clma.app.reliability

import com.clma.app.ui.components.update.shouldPromptChangelog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseHistoryTest {
    private val stable = ReleaseNote(tag_name = "v7.5", published_at = "2026-11-29T19:14:00Z")
    private val older = ReleaseNote(tag_name = "v7.4", published_at = "2026-11-27T19:14:00Z")
    private val preview = ReleaseNote(tag_name = "v7.6-rc.1", published_at = "2026-12-01T19:14:00Z", prerelease = true)

    @Test fun paginatesInNewestOrderWithoutDuplicatesOrChangingRefreshTime() {
        val first = ReleaseHistory().withPage(1, ReleaseNotePage(listOf(stable, preview), true), 1000L)
        val second = first.withPage(2, ReleaseNotePage(listOf(older, stable), false), 2000L)
        assertEquals(listOf(preview, stable, older), second.notes)
        assertEquals(stable, second.latestStable)
        assertEquals(1000L, second.lastRefresh)
        assertNull(second.nextPage)
    }

    @Test fun manualRefreshRestartsPagingAndCanReplaceOldContent() {
        val previous = ReleaseHistory(listOf(older), 1000L, 4)
        val refreshed = previous.withPage(1, ReleaseNotePage(listOf(stable), true), 3000L)
        assertEquals(listOf(stable), refreshed.notes)
        assertEquals(3000L, refreshed.lastRefresh)
        assertEquals(2, refreshed.nextPage)
    }

    @Test fun bundledVersionsAreAvailableWithoutInternetAndRemainAfterRemoteRefresh() {
        val bundled = listOf(
            ReleaseNote(tag_name = "v7.4", body = "bundled"),
            ReleaseNote(tag_name = "v7.10", body = "current"),
        )
        assertEquals(listOf("v7.10", "v7.4"), displayReleaseHistory(bundled, emptyList()).map { it.tag_name })
        val merged = displayReleaseHistory(bundled, listOf(older.copy(body = "remote"), stable))
        assertEquals(listOf("v7.10", "v7.5", "v7.4"), merged.map { it.tag_name })
        assertEquals("bundled", merged.last().body)
        assertEquals(older.published_at, merged.last().published_at)
    }

    @Test fun onlyMatchingTagHighlightsInstalledRelease() {
        assertTrue(isInstalledRelease("v7.5", "7.5"))
        assertFalse(isInstalledRelease("v7.5-rc.1", "7.5"))
    }

    @Test fun automaticPromptCanBeDisabledWithoutRewritingPerVersionSuppression() {
        assertTrue(shouldPromptChangelog(true, true, false, "75", null))
        assertFalse(shouldPromptChangelog(true, false, false, "75", null))
        assertFalse(shouldPromptChangelog(true, true, false, "75", "75"))
        assertFalse(shouldPromptChangelog(true, true, true, "75", null))
        assertFalse(shouldPromptChangelog(false, true, false, "75", null))
    }
}
