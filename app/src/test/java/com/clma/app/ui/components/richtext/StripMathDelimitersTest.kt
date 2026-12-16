package com.clma.app.ui.components.richtext

import org.junit.Assert.assertEquals
import org.junit.Test

class StripMathDelimitersTest {
    @Test
    fun removesSurroundingDelimiters() {
        assertEquals("x^2", stripMathDelimiters("  \$x^2\$ "))
        assertEquals("x^2", stripMathDelimiters("\$\$x^2\$\$"))
        assertEquals("a+b", stripMathDelimiters("\\(a+b\\)"))
        assertEquals("a+b", stripMathDelimiters("\\[a+b\\]"))
    }

    @Test
    fun keepsTextWithoutFullDelimiters() {
        assertEquals("x^2", stripMathDelimiters("x^2"))
    }

    @Test
    fun capturesFirstPairWhenDelimitersRepeat() {
        assertEquals("a", stripMathDelimiters("\$a\$b\$"))
        assertEquals("a", stripMathDelimiters("\$\$a\$\$b\$\$"))
        assertEquals("x", stripMathDelimiters("\$x\$ + \$y\$"))
    }
}
