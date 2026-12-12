package com.clma.app.ui.pages.setting.scheduledjobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * Covers the pure cron parser behind the localized Compose schedule summary.
 * User-facing Android strings and locale-dependent formatting are separate from parsing.
 */
class ScheduledJobSummariesTest {
    @Test fun `cron macro shortcuts`() {
        val midnight = LocalTime.MIDNIGHT
        assertEquals(ScheduledCron.Interval(1, "h"), parseScheduledCron("@hourly"))
        assertEquals(ScheduledCron.Time(midnight), parseScheduledCron("@daily"))
        assertEquals(ScheduledCron.Time(midnight), parseScheduledCron("@midnight"))
        assertEquals(ScheduledCron.Time(midnight, listOf(DayOfWeek.SUNDAY)), parseScheduledCron("@weekly"))
        assertEquals(ScheduledCron.Named(monthly = true), parseScheduledCron("@monthly"))
        assertEquals(ScheduledCron.Named(monthly = false), parseScheduledCron("@yearly"))
        assertEquals(ScheduledCron.Named(monthly = false), parseScheduledCron("@annually"))
    }

    @Test fun `cron at-every intervals`() {
        assertEquals(ScheduledCron.Interval(30, "m"), parseScheduledCron("@every 30m"))
        assertEquals(ScheduledCron.Interval(2, "h"), parseScheduledCron("@every 2h"))
    }

    @Test fun `cron minute and hour steps`() {
        assertEquals(ScheduledCron.Interval(1, "m"), parseScheduledCron("*/1 * * * *"))
        assertEquals(ScheduledCron.Interval(15, "m"), parseScheduledCron("*/15 * * * *"))
        assertEquals(ScheduledCron.Interval(1, "h"), parseScheduledCron("0 */1 * * *"))
        assertEquals(ScheduledCron.Interval(6, "h"), parseScheduledCron("0 */6 * * *"))
    }

    @Test fun `cron fixed daily times`() {
        assertEquals(ScheduledCron.Time(LocalTime.of(9, 0)), parseScheduledCron("0 9 * * *"))
        assertEquals(ScheduledCron.Time(LocalTime.of(23, 5)), parseScheduledCron("5 23 * * *"))
    }

    @Test fun `cron weekdays by name and number`() {
        val days = listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        val expected = ScheduledCron.Time(LocalTime.of(9, 0), days)
        assertEquals(expected, parseScheduledCron("0 9 * * MON,WED,FRI"))
        assertEquals(expected, parseScheduledCron("0 9 * * 1,3,5"))
    }

    @Test fun `unsupported and unset cron fall back to the original expression or an empty state`() {
        listOf("0 9 1-15 * *", "not a cron", "", null, "0 9 * * MON-FRI").forEach {
            assertNull(parseScheduledCron(it))
        }
    }
}
