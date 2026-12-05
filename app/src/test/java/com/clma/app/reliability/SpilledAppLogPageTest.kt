package com.clma.app.reliability

import com.clma.app.data.ai.tools.ToolOutputReader
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SpilledAppLogPageTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `long log page is saved with real line breaks and keeps its live log cursor`() {
        val target = folder.newFolder("outputs")
        val file = "call_logs.txt"
        val text = "head\n" + "ordinary log line\n".repeat(400) + "hidden debug marker\n" +
            "another log line\n".repeat(400) + "tail"
        val original = AppLogReader.read(text, "", 0, 1_000, text.length - 2)
        val preview = checkNotNull(spillAppLogPage(original.toString(), file, null) {
            File(target, file).writeText(it)
            true
        })
        val payload = Json.parseToJsonElement(preview).jsonObject
        for (key in listOf("start_index", "total_chars", "next_start_index", "truncated")) {
            assertEquals(original.getValue(key), payload.getValue(key))
        }
        assertEquals(file, payload.getValue("spilled_file").jsonPrimitive.content)
        assertTrue(preview.length < original.toString().length / 2)
        assertEquals(original.getValue("text").jsonPrimitive.content, File(target, file).readText())
        val matches = ToolOutputReader.read(target, file, pattern = "hidden debug marker", maxChars = 200)
        assertEquals(1, matches.returned_lines)
        assertTrue(matches.content.contains("hidden debug marker"))
    }

    @Test
    fun `small pages and tighter result budgets do not create a spill`() {
        val file = "call_logs.txt"
        val small = AppLogReader.read("short log", "", 0, 10, 100)
        val long = AppLogReader.read("x".repeat(4_000), "", 0, 10, 4_000)
        assertNull(spillAppLogPage(small.toString(), file, null) { error("unexpected spill") })
        assertNull(spillAppLogPage(long.toString(), file, 300) { error("unexpected spill") })
        assertNull(spillAppLogPage(long.toString(), file, 481) { error("unexpected spill") })
        assertNull(spillAppLogPage("{\"error\":\"unavailable\"}", file, null) { error("unexpected spill") })
    }

    @Test
    fun `failed spill does not advertise an unavailable snapshot`() {
        val long = AppLogReader.read("x".repeat(4_000), "", 0, 10, 4_000)
        assertNull(spillAppLogPage(long.toString(), "call_logs.txt", null) { false })
    }
}
