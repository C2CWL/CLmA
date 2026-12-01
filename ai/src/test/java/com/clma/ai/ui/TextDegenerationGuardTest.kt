package com.clma.ai.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextDegenerationGuardTest {

    @Test
    fun `repeated short tail lines trip the guard`() {
        val guard = TextDegenerationGuard()
        assertFalse(guard.observe("Here is the answer:\n"))
        assertFalse(guard.observe("**summary**\n"))
        // 7 lines is still tolerated.
        repeat(TextDegenerationGuard.REPEATED_LINE_THRESHOLD - 1) {
            assertFalse(guard.observe("**\n"))
        }
        // The 8th identical short line trips.
        assertTrue(guard.observe("**\n"))
        assertTrue(guard.hasTripped())
        // Once tripped, later healthy deltas cannot un-trip it.
        assertTrue(guard.observe("all done"))
    }

    @Test
    fun `degenerate tail length covers exactly the repeated run`() {
        val guard = TextDegenerationGuard()
        guard.observe("intro\n")
        repeat(TextDegenerationGuard.REPEATED_LINE_THRESHOLD) {
            guard.observe("**\n")
        }
        // "**\n" is 3 chars, 8 of them = 24 trailing chars.
        assertEquals(24, guard.degenerateTailLength())
    }

    @Test
    fun `crlf repeated tail lines also trip`() {
        val guard = TextDegenerationGuard()
        repeat(TextDegenerationGuard.REPEATED_LINE_THRESHOLD) {
            guard.observe("-\r\n")
        }
        assertTrue(guard.hasTripped())
    }

    @Test
    fun `single long character run trips`() {
        val guard = TextDegenerationGuard()
        assertFalse(guard.observe("prefix\n"))
        assertTrue(guard.observe("*".repeat(TextDegenerationGuard.SINGLE_CHAR_RUN_THRESHOLD)))
    }

    @Test
    fun `normal markdown document does not trip`() {
        val guard = TextDegenerationGuard()
        val doc = buildString {
            append("# Title\n\n")
            append("- first item\n")
            append("- second item\n")
            append("- third item\n")
            append("---\n")
            append("A normal paragraph with enough words to be a long line.\n")
            append("**bold** and *italic* inline.\n")
        }
        // Feed in realistic chunk sizes.
        doc.chunked(16).forEach { chunk ->
            assertFalse("tripped on chunk: $chunk", guard.observe(chunk))
        }
        assertFalse(guard.hasTripped())
        assertEquals(-1, guard.degenerateTailLength())
    }

    @Test
    fun `repeated but separated short lines do not trip`() {
        val guard = TextDegenerationGuard()
        val doc = buildString {
            repeat(TextDegenerationGuard.REPEATED_LINE_THRESHOLD - 1) { append("**\n") }
            append("a normal line that breaks the run\n")
            repeat(TextDegenerationGuard.REPEATED_LINE_THRESHOLD - 1) { append("**\n") }
        }
        assertFalse(guard.observe(doc))
    }

    @Test
    fun `reset clears detector state`() {
        val guard = TextDegenerationGuard()
        repeat(TextDegenerationGuard.REPEATED_LINE_THRESHOLD) { guard.observe("**\n") }
        assertTrue(guard.hasTripped())
        guard.reset()
        assertFalse(guard.hasTripped())
        assertEquals(-1, guard.degenerateTailLength())
        assertFalse(guard.observe("fresh output\n"))
    }
}
