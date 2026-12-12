package com.clma.app.ui.pages.setting.scheduledjobs

import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduledJobSelectionTest {
    @Test fun togglingOneJobKeepsTheOthers() {
        val selected = toggleScheduledJobSelection(setOf("first"), "second")
        assertEquals(setOf("first", "second"), selected)
        assertEquals(setOf("second"), toggleScheduledJobSelection(selected, "first"))
    }

    @Test fun confirmationNeverDeletesJobsAddedAfterSelectAll() {
        val confirmed = setOf("first", "removed", "second")
        val nowVisible = setOf("first", "second", "new")
        assertEquals(setOf("first", "second"), selectedScheduledJobIds(confirmed, nowVisible))
    }

    @Test fun changedVisibilityDropsObsoleteSelection() {
        assertEquals(emptySet<String>(), selectedScheduledJobIds(setOf("old"), setOf("other")))
    }
}
