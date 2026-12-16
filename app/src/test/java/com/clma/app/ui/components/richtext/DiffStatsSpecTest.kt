package com.clma.app.ui.components.richtext

import org.junit.Assert.assertEquals
import org.junit.Test

class DiffStatsSpecTest {
    @Test
    fun countsAddedAndRemovedLinesWithoutFileHeaders() {
        val diff = """
            --- a/x.txt
            +++ b/x.txt
            @@ -1,3 +1,3 @@
             same
            -old
            +new
            +extra
        """.trimIndent()
        assertEquals(DiffStats(2, 1), parseDiffStats(diff))
    }

    @Test
    fun emptyDiffHasZeroStats() {
        assertEquals(DiffStats(0, 0), parseDiffStats(""))
    }
}
