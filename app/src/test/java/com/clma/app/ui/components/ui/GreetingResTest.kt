package com.clma.app.ui.components.ui

import com.clma.app.R
import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingResTest {
    @Test
    fun hourRangesMapToGreetings() {
        for (h in 0..4) assertEquals("h=$h", R.string.menu_page_night_greeting, greetingResForHour(h))
        for (h in 5..11) assertEquals("h=$h", R.string.menu_page_morning_greeting, greetingResForHour(h))
        for (h in 12..17) assertEquals("h=$h", R.string.menu_page_afternoon_greeting, greetingResForHour(h))
        for (h in 18..22) assertEquals("h=$h", R.string.menu_page_evening_greeting, greetingResForHour(h))
        assertEquals(R.string.menu_page_night_greeting, greetingResForHour(23))
    }
}
