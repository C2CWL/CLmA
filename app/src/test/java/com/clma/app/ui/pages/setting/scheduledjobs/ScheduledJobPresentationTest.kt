package com.clma.app.ui.pages.setting.scheduledjobs

import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

class ScheduledJobPresentationTest {
    @Test fun searchMatchesWordsAcrossNameIdAndProvider() {
        val fields = arrayOf("GPT 5 Mini", "gpt-5-mini", "OpenAI 兼容")
        assertTrue(scheduledModelMatches(scheduledModelQuery(" OpenAI \t MINI "), *fields))
        assertTrue(scheduledModelMatches(scheduledModelQuery("gpt-5 兼容"), *fields))
        assertTrue(scheduledModelMatches(scheduledModelQuery(" "), *fields))
        assertFalse(scheduledModelMatches(scheduledModelQuery("Google mini"), *fields))
    }

    @Test fun weekdayAndIntervalPlansHaveStructuredValues() {
        assertEquals(ScheduledCron.Time(LocalTime.of(9, 15)), parseScheduledCron("15 9 * * *"))
        assertEquals(ScheduledCron.Time(LocalTime.of(9, 15), listOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)),
            parseScheduledCron("15 9 * * MON,5"))
        assertEquals(ScheduledCron.Interval(2, "h"), parseScheduledCron("0 */2 * * *"))
        assertEquals(ScheduledCron.Interval(30, "m"), parseScheduledCron("@every 30m"))
    }

    @Test fun unsupportedCronIsRenderedWithoutGuessing() {
        assertNull(parseScheduledCron("0 9 1 * *"))
        assertNull(parseScheduledCron("0 9 * * MON-FRI"))
        assertNull(parseScheduledCron("62 72 * * *"))
        assertNull(parseScheduledCron(null))
    }
}
