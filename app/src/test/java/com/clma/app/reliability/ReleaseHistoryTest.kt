package com.clma.app.reliability

import com.clma.app.ui.components.update.shouldPromptChangelog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseHistoryTest {
    @Test fun versionOrderDoesNotCompareDigitStringsLexicographically() {
        val versions = listOf("7.4", "7.9", "7.10")
        assertEquals(
            listOf("7.10", "7.9", "7.4"),
            sortedBundledReleaseNotes(versions.map { BundledReleaseNote(it, it) }).map { it.version },
        )
        assertTrue(isOfficialVersionNewer("v7.10", "7.9"))
        assertFalse(isOfficialVersionNewer("v7.10", "7.10"))
        assertFalse(isOfficialVersionNewer("v7.9", "7.10"))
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
