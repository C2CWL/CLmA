package com.clma.app.ui.components.message

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.clma.app.data.usage.UsageCallView
import com.clma.app.data.usage.UsagePurpose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TurnUsageCardTest {
    @Test
    fun separatesCacheWriteAndUnknownFromMisses() {
        val data = usageCardInput(listOf(call(100, 70, true, write = 20), call(80, 0, false)))
        assertEquals(TurnUsageInput(70, 20, 10, 80, true, 70), data)
        assertEquals(TurnUsageInput(0, 0, 0, 10, false, null), usageCardInput(listOf(call(10, 0, false))))
    }

    @Test
    fun usesReportedMissAndDoesNotInventCacheHits() {
        assertEquals(
            TurnUsageInput(0, 15, 20, 5, true, null),
            usageCardInput(listOf(call(40, 0, false, miss = 20, write = 15))),
        )
    }

    @Test
    fun contextUsesLatestChatCallAndNotAuxiliaryCallsOrRepeatedContext() {
        val calls = listOf(
            call(400, 0, false, purpose = UsagePurpose.MAIN),
            call(500, 0, false, purpose = UsagePurpose.TOOL_LOOP),
            call(999, 0, false, purpose = UsagePurpose.MEMORY_EXTRACT),
        )
        assertEquals(510L, usageCardLastContext(calls, "test-model"))
        assertNull(usageCardLastContext(calls, "other-model"))
    }

    @Test
    fun cardPrefersAboveAndFlipsBelowNearTop() {
        val provider = UsageCardPosition(gap = 8, inset = 8)
        val window = IntSize(400, 700)
        val size = IntSize(260, 200)
        assertEquals(IntOffset(120, 292), provider.calculatePosition(IntRect(330, 500, 380, 528), window, LayoutDirection.Ltr, size))
        assertEquals(IntOffset(120, 96), provider.calculatePosition(IntRect(330, 60, 380, 88), window, LayoutDirection.Ltr, size))
        assertEquals(IntOffset(8, 96), provider.calculatePosition(IntRect(3, 60, 45, 88), window, LayoutDirection.Rtl, size))
    }

    private fun call(
        input: Int,
        hits: Int,
        reported: Boolean,
        miss: Int? = null,
        write: Int? = null,
        purpose: UsagePurpose = UsagePurpose.MAIN,
    ) = UsageCallView(
        purpose = purpose.name,
        inputTokens = input,
        outputTokens = 10,
        cachedTokens = hits,
        cachedTokensReported = reported,
        providerCostUsd = null,
        costMicros = null,
        latencyMs = null,
        streaming = false,
        atMs = 0,
        cacheMissTokens = miss,
        cacheWriteTokens = write,
        totalTokens = input + 10,
        modelKey = "test-model",
    )
}
