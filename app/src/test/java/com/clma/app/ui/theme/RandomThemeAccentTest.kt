package com.clma.app.ui.theme

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomThemeAccentTest {
    @Test
    fun coldSessionsNeverRepeatTheLastSeed() {
        val random = Random(343)
        var persisted: Long? = null
        repeat(100) {
            val previous = persisted
            val seed = RandomThemeAccentSession(random).resolve({ persisted }, { persisted = it })
            assertTrue(seed in RandomThemeAccents)
            assertNotEquals(previous, seed)
            assertEquals(seed, persisted)
        }
    }

    @Test
    fun staysStableAcrossCallsInOneProcess() {
        var reads = 0
        var writes = 0
        var last: Long? = RandomThemeAccents.first()
        val session = RandomThemeAccentSession(Random(28))
        fun resolve() = session.resolve(
            previous = { reads++; last },
            persist = { seed -> writes++; last = seed },
        )
        val first = resolve()
        repeat(100) { assertEquals(first, resolve()) }
        assertEquals(1, reads)
        assertEquals(1, writes)
    }

    @Test
    fun unknownPreviousSeedFallsBackToTheCurrentPalette() {
        assertTrue(pickRandomThemeAccent(-1L, Random(39)) in RandomThemeAccents)
    }
}
