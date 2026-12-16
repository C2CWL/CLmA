package com.clma.app.ui.components.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupReminderDueTest {
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun disabledReminderIsNeverDue() {
        assertFalse(isBackupReminderDue(false, 0L, 1, 100 * day))
    }

    @Test
    fun dueOnlyAfterMoreThanIntervalDays() {
        val last = 10 * day
        assertFalse(isBackupReminderDue(true, last, 3, last + 3 * day))
        assertTrue(isBackupReminderDue(true, last, 3, last + 3 * day + 1))
    }

    @Test
    fun neverBackedUpUsesEpochAsLastTime() {
        assertTrue(isBackupReminderDue(true, 0L, 7, 8 * day))
    }

    @Test
    fun daysSinceIsWholeDays() {
        assertEquals(2L, daysSinceBackup(0L, 2 * day + day / 2))
    }
}
