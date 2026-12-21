package com.clma.app.ui.components.message

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.clma.app.data.usage.UsageCallView
import com.clma.app.data.usage.UsagePurpose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun openingCallStaysVisibleAndToolFollowUpsKeepTheirOrder() {
        val compaction = call(100, 0, false, purpose = UsagePurpose.COMPACTION)
        val first = call(200, 0, true, purpose = UsagePurpose.MAIN)
        val tool1 = call(300, 0, true, purpose = UsagePurpose.TOOL_LOOP)
        val tool2 = call(400, 330, true, purpose = UsagePurpose.TOOL_LOOP)
        val otherMain = call(500, 0, false, purpose = UsagePurpose.MAIN)
        val details = usageCardCallDetails(listOf(compaction, first, tool1, otherMain, tool2))
        assertEquals(listOf(first, otherMain), details.groups.map { it.opening })
        assertEquals(listOf(tool1), details.groups[0].toolContinuations)
        assertEquals(listOf(tool2), details.groups[1].toolContinuations)
        assertEquals(listOf(compaction), details.other)
        assertNull(usageCardCallDetails(listOf(compaction, tool1)).groups.single().opening)
    }

    @Test
    fun modelSwitchKeepsEarlierUsageSeparateWithoutDroppingBilledCalls() {
        val original = call(1000, 0, true).copy(modelKey = "old")
        val retry = call(2000, 0, true)
        val tools = List(8) { call(100, 80, true, purpose = UsagePurpose.TOOL_LOOP) }
        val calls = listOf(original, retry) + tools
        val details = usageCardCallDetails(calls)
        assertEquals(listOf(1010L, 2890L), details.groups.map { it.tokens })
        assertEquals(tools, details.groups.last().toolContinuations)
        assertEquals(calls, details.groups.flatMap { it.calls })
        assertEquals(emptyList<UsageCallView>(), details.other)
    }

    @Test
    fun motionPivotTracksTheFooterInBothLayoutDirectionsAndAfterClamping() {
        val window = IntSize(400, 700)
        val size = IntSize(260, 200)
        var pivot = -1f
        val position = UsageCardPosition(gap = 8, inset = 8) { pivot = it }

        val ltr = position.calculatePosition(IntRect(330, 500, 380, 528), window, LayoutDirection.Ltr, size)
        assertEquals(355f, ltr.x + pivot * size.width, .001f)
        val rtl = position.calculatePosition(IntRect(20, 500, 70, 528), window, LayoutDirection.Rtl, size)
        assertEquals(45f, rtl.x + pivot * size.width, .001f)
        val clamped = position.calculatePosition(IntRect(0, 40, 8, 48), window, LayoutDirection.Ltr, size)
        assertEquals(8, clamped.x)
        assertEquals(0f, pivot, .001f)
    }

    @Test
    fun cardKeepsItsSideWhenDetailsExpand() {
        val window = IntSize(400, 700)
        val anchor = IntRect(330, 240, 380, 272)
        assertFalse(usageCardOpensBelow(224f, 412f, 168f))
        assertTrue(usageCardOpensBelow(70f, 412f, 168f))
        val position = UsageCardPosition(gap = 8, inset = 8, fixedBelow = false)
        val closedDetails = position.calculatePosition(anchor, window, LayoutDirection.Ltr, IntSize(260, 120))
        val openDetails = position.calculatePosition(anchor, window, LayoutDirection.Ltr, IntSize(260, 220))
        assertEquals(232, closedDetails.y + 120)
        assertEquals(232, openDetails.y + 220)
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
