package com.clma.app.ui.components.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberInputParseTest {
    @Test
    fun acceptsSignedIntegersAndDecimals() {
        for (s in listOf("0", "12", "-3", "+4", "1.5", "-0.25")) assertTrue(s, s.isValidNumberInput())
    }

    @Test
    fun rejectsEmptyAndMalformedText() {
        for (s in listOf("", "-", "+", "1.", ".5", "1,5", "abc", "1e3", " 1")) assertFalse(s, s.isValidNumberInput())
    }

    @Test
    fun parsesIntoTheSameType() {
        assertEquals(42, parseNumberInput("42", 0))
        assertEquals(1.5f, parseNumberInput("1.5", 0f))
        assertEquals(2.25, parseNumberInput("2.25", 0.0))
    }

    @Test
    fun overflowAndUnsupportedTypesGiveNull() {
        assertNull(parseNumberInput("99999999999", 0))
        assertNull(parseNumberInput("3", 0L))
        assertNull(parseNumberInput("x", 0))
    }
}
