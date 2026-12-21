package com.clma.app.data.usage

import com.clma.ai.core.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageTurnViewTest {

    @Test
    fun `tokens per second uses only the calls that reported a latency`() {
        val view = TurnUsageView(
            calls = listOf(
                call(output = 100, latencyMs = 2_000),
                call(output = 50, latencyMs = 1_000),
                call(output = 999, latencyMs = null),
            ),
            inputTokens = 0,
            outputTokens = 1_149,
            cacheHitTokens = 0,
            cachePromptTokens = 0,
            cacheReported = false,
            providerCostUsd = null,
            costMicros = null,
        )

        assertEquals(150L, view.measuredOutputTokens)
        assertEquals(3_000L, view.generationMs)
        assertEquals(50.0, view.tokensPerSecond!!, 1e-9)
    }

    @Test
    fun `tokens per second is null when no call reported a latency`() {
        val view = TurnUsageView(
            calls = listOf(call(output = 10, latencyMs = null)),
            inputTokens = 0,
            outputTokens = 10,
            cacheHitTokens = 0,
            cachePromptTokens = 0,
            cacheReported = false,
            providerCostUsd = null,
            costMicros = null,
        )

        assertNull(view.tokensPerSecond)
    }

    @Test
    fun `turn first output survives subsequent tool calls and ignores unrelated output`() {
        val nodes = listOf(
            TurnNode("user", MessageRole.USER, 1_000, null),
            TurnNode("reply", MessageRole.ASSISTANT, 1_400, null),
        )
        val opening = row("opening", 2_000, streaming = true).copy(
            firstOutputStartMs = 1_100, firstOutputMs = 350,
        )
        val toolNext = row("tool", 5_000, UsagePurpose.TOOL_LOOP, streaming = true).copy(
            firstOutputStartMs = 4_500, firstOutputMs = 50,
        )
        val auxiliary = row("aux", 1_500, UsagePurpose.COMPACTION, streaming = true).copy(
            firstOutputStartMs = 1_000, firstOutputMs = 20,
        )
        fun footer(vararg rows: UsageRecordEntity) =
            UsageTurnViewFactory.footersFor(nodes, rows.toList(), liveMessageId = "reply").getValue("reply")
        assertEquals(450L, footer(opening, auxiliary).firstOutputMs)
        assertEquals(450L, footer(auxiliary, toolNext, opening).firstOutputMs)
        assertEquals(3_550L, footer(toolNext, auxiliary).firstOutputMs)
        assertNull(footer(auxiliary, row("legacy", 2_500, latencyMs = 600)).firstOutputMs)
        assertNull(footer(opening.copy(firstOutputStartMs = 900)).firstOutputMs)
    }

    private fun call(output: Int, latencyMs: Long?): UsageCallView = UsageCallView(
        purpose = UsagePurpose.MAIN.name,
        inputTokens = 0,
        outputTokens = output,
        cachedTokens = 0,
        cachedTokensReported = false,
        providerCostUsd = null,
        costMicros = null,
        latencyMs = latencyMs,
        streaming = true,
        atMs = 0L,
    )

    private fun row(
        id: String,
        atMs: Long,
        purpose: UsagePurpose = UsagePurpose.MAIN,
        input: Int = 0,
        output: Int = 0,
        cached: Int = 0,
        cachedReported: Boolean = false,
        providerCostUsd: Double? = null,
        costMicros: Long? = null,
        latencyMs: Long? = null,
        streaming: Boolean = false,
    ) = UsageRecordEntity(
        id = id,
        createdAtMs = atMs,
        purpose = purpose.name,
        inputTokens = input,
        outputTokens = output,
        totalTokens = input + output,
        cachedTokens = cached,
        cachedTokensReported = cachedReported,
        providerCostUsd = providerCostUsd,
        costMicros = costMicros,
        latencyMs = latencyMs,
        streaming = streaming,
    )

    // ---- windows -------------------------------------------------------------------------

    @Test
    fun `windows end where the next node begins and the last is open-ended`() {
        val windows = UsageTurnViewFactory.windowsFor(
            listOf("m1" to 100L, "m2" to 500L, "m3" to 900L)
        )

        assertEquals(3, windows.size)
        assertEquals("m1", windows[0].first)
        assertEquals(UsageTurnWindow(100L, 500L), windows[0].second)
        assertEquals(UsageTurnWindow(500L, 900L), windows[1].second)
        assertEquals(UsageTurnWindow(900L, Long.MAX_VALUE), windows[2].second)
    }

    @Test
    fun `a non-increasing start becomes an empty window, never a reversed one`() {
        val windows = UsageTurnViewFactory.windowsFor(listOf("m1" to 100L, "m2" to 100L))

        // m1 loses its share; m2 still gets everything from 100 on.
        assertEquals(UsageTurnWindow(100L, 100L), windows[0].second)
        assertFalse(windows[0].second.contains(100L))
        assertEquals(UsageTurnWindow(100L, Long.MAX_VALUE), windows[1].second)
        assertTrue(windows[1].second.contains(100L))
    }

    // ---- purpose filter ------------------------------------------------------------------

    @Test
    fun `title and suggestion are not part of a turn`() {
        assertFalse(UsageTurnViewFactory.isTurnCall(UsagePurpose.TITLE.name))
        assertFalse(UsageTurnViewFactory.isTurnCall(UsagePurpose.SUGGESTION.name))
    }

    @Test
    fun `every other purpose stays in the turn`() {
        val kept = listOf(
            UsagePurpose.MAIN,
            UsagePurpose.TOOL_LOOP,
            UsagePurpose.COMPACTION,
            UsagePurpose.MEMORY_EXTRACT,
            UsagePurpose.SUBAGENT,
            UsagePurpose.CRON,
            UsagePurpose.WORKFLOW,
            UsagePurpose.SKILL_TEST,
            UsagePurpose.TRANSLATION,
            UsagePurpose.UNKNOWN,
        )
        for (purpose in kept) {
            assertTrue(purpose.name, UsageTurnViewFactory.isTurnCall(purpose.name))
        }
    }

    // ---- aggregation ---------------------------------------------------------------------

    @Test
    fun `aggregate sums every call and lists them oldest first`() {
        val view = UsageTurnViewFactory.aggregate(
            listOf(
                row("b", 200L, input = 30, output = 5),
                row("a", 100L, input = 10, output = 2),
            )
        )

        assertEquals(2, view.callCount)
        assertEquals(listOf(100L, 200L), view.calls.map { it.atMs })
        assertEquals(40L, view.inputTokens)
        assertEquals(7L, view.outputTokens)
    }

    @Test
    fun `cache rate only counts rows that reported cache fields`() {
        val view = UsageTurnViewFactory.aggregate(
            listOf(
                // Reports nothing about cache: its 1000 input tokens must not enter the rate.
                row("a", 100L, input = 1000, output = 1, cached = 0, cachedReported = false),
                row("b", 200L, input = 100, output = 1, cached = 80, cachedReported = true),
                row("c", 300L, input = 50, output = 1, cached = 30, cachedReported = true),
            )
        )

        assertTrue(view.cacheReported)
        assertEquals(110L, view.cacheHitTokens)
        assertEquals(150L, view.cachePromptTokens)
        // The unreported row still counts toward the raw input total.
        assertEquals(1150L, view.inputTokens)
    }

    @Test
    fun `cache is absent when no row reported it`() {
        val view = UsageTurnViewFactory.aggregate(
            listOf(row("a", 100L, input = 10, output = 1, cached = 0, cachedReported = false))
        )

        assertFalse(view.cacheReported)
        assertEquals(0L, view.cacheHitTokens)
        assertEquals(0L, view.cachePromptTokens)
    }

    @Test
    fun `costs sum only over the rows that carry them`() {
        val view = UsageTurnViewFactory.aggregate(
            listOf(
                row("a", 100L, providerCostUsd = 0.001, costMicros = 1000L),
                row("b", 200L, providerCostUsd = null, costMicros = 250L),
            )
        )

        assertEquals(0.001, view.providerCostUsd!!, 1e-12)
        assertEquals(1250L, view.costMicros)
        assertFalse(view.estimatedCostOnly)
    }

    @Test
    fun `a turn with only a computed price is estimated`() {
        val view = UsageTurnViewFactory.aggregate(
            listOf(row("a", 100L, providerCostUsd = null, costMicros = 700L))
        )

        assertNull(view.providerCostUsd)
        assertEquals(700L, view.costMicros)
        assertTrue(view.estimatedCostOnly)
    }

    @Test
    fun `an unpriced turn stays null, never zero`() {
        val view = UsageTurnViewFactory.aggregate(listOf(row("a", 100L)))

        assertNull(view.providerCostUsd)
        assertNull(view.costMicros)
        assertFalse(view.estimatedCostOnly)
    }

    // ---- window assignment ---------------------------------------------------------------

    @Test
    fun `a row on a boundary belongs to the later window only`() {
        val windows = UsageTurnViewFactory.windowsFor(listOf("m1" to 100L, "m2" to 500L))
        val records = listOf(
            row("early", 100L),
            row("onBoundary", 500L),
            row("late", 900L),
        )

        val byMessage = UsageTurnViewFactory.map(windows, records)

        assertEquals(listOf(100L), byMessage.getValue("m1").calls.map { it.atMs })
        assertEquals(listOf(500L, 900L), byMessage.getValue("m2").calls.map { it.atMs })
        assertEquals(1, byMessage.getValue("m1").callCount)
        assertEquals(2, byMessage.getValue("m2").callCount)
    }

    @Test
    fun `title and suggestion rows in the window are dropped`() {
        val windows = UsageTurnViewFactory.windowsFor(listOf("m1" to 100L, "m2" to 500L))
        val records = listOf(
            row("main", 120L, input = 10, output = 1),
            row("title", 300L, purpose = UsagePurpose.TITLE, input = 999, output = 9),
            row("suggestion", 400L, purpose = UsagePurpose.SUGGESTION, input = 999, output = 9),
        )

        val view = UsageTurnViewFactory.map(windows, records).getValue("m1")

        assertEquals(1, view.callCount)
        assertEquals(10L, view.inputTokens)
    }

    @Test
    fun `a window with no rows is absent from the map`() {
        val windows = UsageTurnViewFactory.windowsFor(listOf("m1" to 100L, "m2" to 500L))

        assertTrue(UsageTurnViewFactory.map(windows, emptyList()).isEmpty())
        assertNull(UsageTurnViewFactory.turnUsageFor(emptyList(), windows[0].second))
    }

    // ---- D6 footers ----------------------------------------------------------------------

    @Test
    fun `a footer spans the user message that opened the turn to the reply's finish`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, createdAtMs = 1_000L, finishedAtMs = null),
            TurnNode("a1", MessageRole.ASSISTANT, createdAtMs = 1_200L, finishedAtMs = 6_000L),
        )
        val records = listOf(row("m1", 1_500L, input = 10, output = 4))

        val footer = UsageTurnViewFactory.footersFor(nodes, records).getValue("a1")

        assertEquals(1_000L, footer.startedAtMs)
        assertEquals(6_000L, footer.finishedAtMs)
        assertFalse(footer.running)
        assertEquals(10L, footer.usage!!.inputTokens)
    }

    @Test
    fun `a finished turn is not stretched by the next user message`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, 6_000L),
            TurnNode("u2", MessageRole.USER, 90_000L, null),
        )
        val records = listOf(row("m1", 1_500L))

        val footer = UsageTurnViewFactory.footersFor(nodes, records).getValue("a1")

        // 6s, not the ~89s that ending at the next node would have produced.
        assertEquals(6_000L, footer.finishedAtMs)
    }

    @Test
    fun `the running turn gets a footer before its first row lands`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, null),
        )

        val footer = UsageTurnViewFactory
            .footersFor(nodes, emptyList(), liveMessageId = "a1")
            .getValue("a1")

        assertTrue(footer.running)
        assertNull(footer.usage)
        assertNull(footer.finishedAtMs)
        assertEquals(1_000L, footer.startedAtMs)
    }

    @Test
    fun `a running turn keeps the rows that have already landed`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, 9_000L),
        )
        val records = listOf(row("m1", 1_500L, input = 10, output = 1))

        val footer = UsageTurnViewFactory
            .footersFor(nodes, records, liveMessageId = "a1")
            .getValue("a1")

        // Still running ignores the stale finish stamped by the last completed call.
        assertTrue(footer.running)
        assertNull(footer.finishedAtMs)
        assertEquals(1, footer.usage!!.callCount)
    }

    @Test
    fun `an interrupted half carries its usage into the final reply`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            // 被插话打断的前半：没有 finalize，finishedAt 保持 null。
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, null),
            TurnNode("u2", MessageRole.USER, 5_000L, null),
            TurnNode("a2", MessageRole.ASSISTANT, 5_200L, 9_000L),
        )
        val records = listOf(
            row("m1", 1_500L, input = 10, output = 4),
            row("m2", 5_500L, input = 20, output = 8),
        )

        val footers = UsageTurnViewFactory.footersFor(nodes, records)

        assertFalse(footers.containsKey("a1"))
        val footer = footers.getValue("a2")
        assertEquals(30L, footer.usage!!.inputTokens)
        assertEquals(12L, footer.usage.outputTokens)
        assertEquals(2, footer.usage.callCount)
    }

    @Test
    fun `a node with no rows that is not running gets no footer`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, 6_000L),
        )

        assertTrue(UsageTurnViewFactory.footersFor(nodes, emptyList()).isEmpty())
    }

    @Test
    fun `user nodes never get a footer`() {
        val nodes = listOf(TurnNode("u1", MessageRole.USER, 1_000L, 2_000L))

        assertTrue(UsageTurnViewFactory.footersFor(nodes, emptyList(), liveMessageId = "u1").isEmpty())
    }

    @Test
    fun `a tool loop split into several assistant nodes reports one footer for the whole turn`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, 3_000L),
            TurnNode("a2", MessageRole.ASSISTANT, 4_000L, 6_000L),
            TurnNode("a3", MessageRole.ASSISTANT, 7_000L, 9_000L),
        )
        val records = listOf(
            row("r1", 1_500L, input = 10, output = 1),
            row("r2", 4_500L, input = 20, output = 2),
            row("r3", 7_500L, input = 30, output = 3),
        )

        val footers = UsageTurnViewFactory.footersFor(nodes, records)

        // 中间节点不再各出一个 footer：整轮的调用都归到这条回复的最后一段。
        assertFalse(footers.containsKey("a1"))
        assertFalse(footers.containsKey("a2"))
        val footer = footers.getValue("a3")
        assertEquals(60L, footer.usage!!.inputTokens)
        assertEquals(6L, footer.usage.outputTokens)
        assertEquals(3, footer.usage.callCount)
        assertEquals(1_000L, footer.startedAtMs)
        assertEquals(9_000L, footer.finishedAtMs)
    }

    @Test
    fun `the footers add up to every row the ledger holds`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, 6_000L),
            TurnNode("u2", MessageRole.USER, 10_000L, null),
            TurnNode("a2", MessageRole.ASSISTANT, 10_200L, 12_000L),
            TurnNode("a3", MessageRole.ASSISTANT, 13_000L, 15_000L),
        )
        val records = listOf(
            row("r1", 1_500L, input = 10, output = 1),
            row("r2", 10_500L, input = 20, output = 2),
            row("r3", 13_500L, input = 30, output = 3),
        )

        val footers = UsageTurnViewFactory.footersFor(nodes, records)

        // 与聊天顶栏的求和口径一致，两者不会再各说各话。
        val summed = footers.values.mapNotNull { it.usage }.sumOf { it.inputTokens + it.outputTokens }
        assertEquals(66L, summed)
    }

    @Test
    fun `an interjection keeps one turn even when the reply is split into several nodes`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, null),
            TurnNode("u2", MessageRole.USER, 5_000L, null),
            TurnNode("a2", MessageRole.ASSISTANT, 5_200L, 7_000L),
            TurnNode("a3", MessageRole.ASSISTANT, 8_000L, 9_000L),
        )
        val records = listOf(
            row("r1", 1_500L, input = 10, output = 1),
            row("r2", 5_500L, input = 20, output = 2),
            row("r3", 8_500L, input = 30, output = 3),
        )

        val footers = UsageTurnViewFactory.footersFor(nodes, records)

        // 插话不切轮：整轮仍然只有一个 footer，挂在最后一段。
        assertEquals(1, footers.size)
        assertFalse(footers.containsKey("a2"))
        val footer = footers.getValue("a3")
        assertEquals(60L, footer.usage!!.inputTokens)
        assertEquals(3, footer.usage.callCount)
        assertEquals(1_000L, footer.startedAtMs)
    }

    @Test
    fun `an interjection keeps one turn when tool messages surround it`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, null),
            TurnNode("t1", MessageRole.TOOL, 3_000L, null),
            TurnNode("u2", MessageRole.USER, 4_000L, null),
            TurnNode("t2", MessageRole.TOOL, 4_200L, null),
            TurnNode("a2", MessageRole.ASSISTANT, 5_000L, 7_000L),
        )
        val records = listOf(
            row("r1", 1_500L, input = 10, output = 1),
            row("r2", 5_500L, input = 20, output = 2),
        )

        val footers = UsageTurnViewFactory.footersFor(nodes, records)

        assertEquals(1, footers.size)
        val footer = footers.getValue("a2")
        assertEquals(30L, footer.usage!!.inputTokens)
        assertEquals(2, footer.usage.callCount)
        assertEquals(1_000L, footer.startedAtMs)
    }

    @Test
    fun `a tool node never becomes the footer anchor`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, 2_000L),
            TurnNode("t1", MessageRole.TOOL, 3_000L, null),
        )
        val records = listOf(row("r1", 3_500L, input = 10, output = 1))

        val footers = UsageTurnViewFactory.footersFor(nodes, records)

        assertEquals(1, footers.size)
        assertFalse(footers.containsKey("t1"))
        assertEquals(10L, footers.getValue("a1").usage!!.inputTokens)
    }

    @Test
    fun `consecutive interjections do not split the turn`() {
        val nodes = listOf(
            TurnNode("u1", MessageRole.USER, 1_000L, null),
            TurnNode("a1", MessageRole.ASSISTANT, 1_200L, null),
            TurnNode("u2", MessageRole.USER, 3_000L, null),
            TurnNode("u3", MessageRole.USER, 4_000L, null),
            TurnNode("a2", MessageRole.ASSISTANT, 5_000L, 7_000L),
        )
        val records = listOf(
            row("r1", 1_500L, input = 10, output = 1),
            row("r2", 5_500L, input = 20, output = 2),
        )

        val footers = UsageTurnViewFactory.footersFor(nodes, records)

        assertEquals(1, footers.size)
        assertEquals(listOf(3_000L, 4_000L), footers.getValue("a2").interjectionTimesMs)
        assertEquals(30L, footers.getValue("a2").usage!!.inputTokens)
    }
}
