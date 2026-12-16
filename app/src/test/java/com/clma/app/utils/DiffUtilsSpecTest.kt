package com.clma.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiffUtilsSpecTest {
    @Test
    fun unchangedLinesProduceNoPatch() {
        assertNull(generateUnifiedDiff("same", "same", "file"))
        assertNull(generateUnifiedDiff("a\r\nb", "a\nb", "file"))
    }

    @Test
    fun replacementIncludesHeadersAndContext() {
        val diff = generateUnifiedDiff("a\nold\nb", "a\nnew\nb", "dir/file")
        assertEquals("--- a/dir/file\n+++ b/dir/file\n@@ -1,3 +1,3 @@\n a\n-old\n+new\n b", diff)
    }

    @Test
    fun customContextLimitsHunk() {
        val diff = generateUnifiedDiff("a\nb\nc\nd\ne", "a\nb\nX\nd\ne", "f", 1)
        assertEquals("--- a/f\n+++ b/f\n@@ -2,3 +2,3 @@\n b\n-c\n+X\n d", diff)
    }
}
