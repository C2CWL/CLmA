package com.clma.ai.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyRouletteSpecTest {
    private val roulette = KeyRoulette.default()

    @Test
    fun singleKeyIsReturned() {
        assertEquals("abc", roulette.next("abc"))
        assertEquals("abc", roulette.next("  abc \n"))
    }

    @Test
    fun picksOneOfTheSplitKeys() {
        val keys = "a, b\nc\t\td,,e"
        repeat(200) { assertTrue(roulette.next(keys) in setOf("a", "b", "c", "d", "e")) }
    }

    @Test
    fun blankInputIsReturnedUnchanged() {
        assertEquals("", roulette.next(""))
        assertEquals(" , \n", roulette.next(" , \n"))
    }

    @Test
    fun duplicatesDoNotBreakSelection() {
        repeat(50) { assertEquals("k", roulette.next("k k,k")) }
    }
}
