package com.clma.app.ui.pages.setting.scheduledjobs

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduledJobDraftTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-12-11T10:00:00Z").toEpochMilli()
    private val draft = ScheduledJobDraft("Test", "Run", false, "2026-12-11", "19:20", null)

    @Test
    fun `one time jobs use the local date and reject an elapsed time`() {
        assertEquals(Instant.parse("2026-12-11T11:20:00Z").toEpochMilli(), draft.timing(now, zone)?.atUnixMs)
        assertNull(draft.copy(time = "18:00").timing(now, zone))
        assertNull(draft.copy(time = "24:00").timing(now, zone))
    }

    @Test
    fun `daily jobs follow wall clock time`() {
        assertEquals("20 19 * * *", draft.copy(daily = true, date = "").timing(now, zone)?.cronExpression)
    }

    @Test
    fun `one time jobs reject a daylight saving gap`() {
        val gap = draft.copy(date = "2026-03-08", time = "02:30")
        assertNull(gap.timing(0, ZoneId.of("America/New_York")))
    }
}
