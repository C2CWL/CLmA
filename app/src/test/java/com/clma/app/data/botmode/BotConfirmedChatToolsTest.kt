package com.clma.app.data.botmode

import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.HistoricalDisplaySettings
import com.clma.app.data.datastore.HistoricalSettingReceipt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class BotConfirmedChatToolsTest {
    @Test
    fun batchCapsConcurrentCallsAndKeepsFailuresInInputOrder() = runBlocking {
        withTimeout(5_000) {
            val started = AtomicInteger()
            val active = AtomicInteger()
            val peak = AtomicInteger()
            val firstWave = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            var summaryInput = ""
            val tool = BotBatchTool.build(eligible = { true }) { system, input ->
                if (system.startsWith("Summarize")) {
                    summaryInput = input
                    "Combined"
                } else {
                    val concurrency = active.incrementAndGet()
                    peak.accumulateAndGet(concurrency, ::maxOf)
                    if (started.incrementAndGet() == BotBatchTool.PARALLELISM) firstWave.complete(Unit)
                    try {
                        release.await()
                        when (input) {
                            "two" -> error("Model error")
                            "four" -> " "
                            else -> "Processed $input"
                        }
                    } finally {
                        active.decrementAndGet()
                    }
                }
            }
            val input = Json.parseToJsonElement(
                """{"task":"Batch","instructions":"Process","items":["one","two","three","four"]}""",
            )
            assertTrue(tool.needsApproval(input))
            val running = async { tool.execute(input) }
            firstWave.await()
            assertEquals(BotBatchTool.PARALLELISM, started.get())
            release.complete(Unit)
            val message = running.await().single() as UIMessagePart.Text
            val result = Json.decodeFromJsonElement<BotBatchTool.Result>(
                requireNotNull(message.metadata?.get(BotBatchTool.NAME)),
            )
            assertEquals(BotBatchTool.PARALLELISM, peak.get())
            assertEquals(
                listOf(null, BotBatchTool.Failure.MODEL_ERROR, null, BotBatchTool.Failure.EMPTY),
                result.items.map { it.failure },
            )
            assertEquals("Processed three", result.items[2].text)
            assertEquals("""["1. Processed one","3. Processed three"]""", summaryInput)
            assertEquals("Combined", result.summary)
        }
    }

    @Test
    fun settingsAcceptOnlyKnownBooleanChanges() {
        fun parse(json: String) = HistoricalDisplaySettings.parse(Json.parseToJsonElement(json))
        assertEquals(
            HistoricalDisplaySettings.Change(HistoricalDisplaySettings.Setting.MODEL_NAME, false),
            parse("""{"setting":"show_model_name","value":false}"""),
        )
        assertNull(parse("""{"setting":"show_model_name","value":"false"}"""))
        assertNull(parse("""{"setting":"provider","value":true}"""))
        assertNull(parse("""{"setting":"show_model_name","value":true,"approve":true}"""))
    }

    @Test
    fun manualEditInvalidatesUndoAndAStaleSnapshotCannotRestoreIt() {
        val key = HistoricalDisplaySettings.Setting.MODEL_NAME.id
        val applied = DisplaySetting(showModelName = false, botSettingReceipts = mapOf(key to HistoricalSettingReceipt("receipt")))
        val edited = HistoricalDisplaySettings.dropStaleReceipts(applied, applied.copy(showModelName = true))
        assertTrue(edited.botSettingReceipts.isEmpty())
        val restored = HistoricalDisplaySettings.dropStaleReceipts(edited, applied)
        assertFalse(restored.showModelName)
        assertTrue(restored.botSettingReceipts.isEmpty())
        val unrelatedEdit = HistoricalDisplaySettings.dropStaleReceipts(applied, applied.copy(sendOnEnter = true))
        assertEquals(applied.botSettingReceipts, unrelatedEdit.botSettingReceipts)
    }
}
