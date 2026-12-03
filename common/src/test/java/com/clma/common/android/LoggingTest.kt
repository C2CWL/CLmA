package com.clma.common.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

class LoggingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `export includes rotated files in order and redacts older secrets`() {
        val dir = tempFolder.newFolder("export")
        try {
            Logging.init(dir)
            Logging.clear()
            File(dir, "app.log.2").writeText("oldest password=older-secret\n")
            File(dir, "app.log.1").writeText("middle\n")
            File(dir, "app.log").writeText("newest\n")
            Logging.log("ExportTest", "memory entry")
            val text = Logging.exportAsText()
            assertTrue(text.indexOf("oldest") < text.indexOf("middle"))
            assertTrue(text.indexOf("middle") < text.indexOf("newest"))
            assertTrue(text.contains("memory entry"))
            assertFalse(text.contains("older-secret"))
        } finally {
            Logging.clear()
            Logging.resetFileLogForTest()
        }
    }

    @Test
    fun `setRequestLoggingEnabled toggles what isRequestLoggingEnabled reports`() {
        Logging.setRequestLoggingEnabled(false)
        assertFalse(Logging.isRequestLoggingEnabled())

        Logging.setRequestLoggingEnabled(true)
        assertTrue(Logging.isRequestLoggingEnabled())
    }

    @Test
    fun `logRequest drops entries while recording is off unless forced`() {
        try {
            Logging.clear()
            Logging.setRequestLoggingEnabled(false)

            Logging.logRequest(request("https://example.com/ok"))
            assertTrue(Logging.getRequestLogs().isEmpty())

            Logging.logRequest(request("https://example.com/failed"), force = true)
            assertEquals(listOf("https://example.com/failed"), Logging.getRequestLogs().map { it.url })

            Logging.setRequestLoggingEnabled(true)
            Logging.logRequest(request("https://example.com/ok2"))
            assertEquals(
                listOf("https://example.com/ok2", "https://example.com/failed"),
                Logging.getRequestLogs().map { it.url },
            )
        } finally {
            Logging.setRequestLoggingEnabled(true)
            Logging.clear()
        }
    }

    @Test
    fun `version changes on every new log and on clear`() {
        try {
            Logging.clear()
            val start = Logging.version.value

            Logging.log("Test", "hello")
            val afterLog = Logging.version.value
            assertTrue(afterLog > start)

            Logging.logRequest(request("https://example.com/v"), force = true)
            val afterRequest = Logging.version.value
            assertTrue(afterRequest > afterLog)

            Logging.clear()
            assertTrue(Logging.version.value > afterRequest)
            assertTrue(Logging.getRecentLogs().isEmpty())
        } finally {
            Logging.clear()
        }
    }

    @Test
    fun `earlier session lines are returned newest first and current session is not repeated`() {
        val dir = tempFolder.newFolder("logs")
        try {
            File(dir, "app.log").writeText("old line 1\nold line 2\n")
            File(dir, "app.log.1").writeText("older line\n")

            Logging.init(dir, LogLevel.INFO)
            Logging.log("Test", "current session line")

            // The new line really went to disk (that is why it must be filtered out here).
            assertTrue(File(dir, "app.log").readText().contains("current session line"))
            assertEquals(
                listOf("old line 2", "old line 1", "older line"),
                Logging.readEarlierSessionLogs(),
            )
        } finally {
            Logging.clear()
            Logging.resetFileLogForTest()
        }
    }

    @Test
    fun `earlier session lines survive a rotation during the current session`() {
        val dir = tempFolder.newFolder("logs-rotate")
        try {
            // Already over the 1 MB limit, so the first write of this session rotates it.
            val filler = "x".repeat(99) + "\n"
            File(dir, "app.log").writeText("first old line\n" + filler.repeat(10_001) + "last old line\n")

            Logging.init(dir, LogLevel.INFO)
            Logging.log("Test", "current session line")

            assertTrue(File(dir, "app.log.1").exists())
            val earlier = Logging.readEarlierSessionLogs()
            assertEquals("last old line", earlier.first())
            assertEquals("first old line", earlier.last())
            assertFalse(earlier.any { it.contains("current session line") })
        } finally {
            Logging.clear()
            Logging.resetFileLogForTest()
        }
    }

    @Test
    fun `clear removes earlier session logs too`() {
        val dir = tempFolder.newFolder("logs-clear")
        try {
            File(dir, "app.log").writeText("old line\n")
            File(dir, "app.log.1").writeText("older line\n")
            Logging.init(dir, LogLevel.INFO)
            assertEquals(listOf("old line", "older line"), Logging.readEarlierSessionLogs())

            Logging.clear()

            assertTrue(Logging.readEarlierSessionLogs().isEmpty())
            assertFalse(File(dir, "app.log").exists())
            assertFalse(File(dir, "app.log.1").exists())
        } finally {
            Logging.clear()
            Logging.resetFileLogForTest()
        }
    }

    @Test
    fun `without init there are no earlier session logs`() {
        Logging.resetFileLogForTest()
        assertTrue(Logging.readEarlierSessionLogs().isEmpty())
    }

    @Test
    fun `rotation counts incoming UTF-8 bytes and drops the oldest file`() {
        val dir = tempFolder.newFolder("rotation")
        try {
            val filler = "x".repeat(999_800)
            File(dir, "app.log").writeText(filler)
            File(dir, "app.log.1").writeText("middle")
            File(dir, "app.log.2").writeText("oldest")
            Logging.init(dir)

            Logging.log("Rotation", "测".repeat(100))

            assertTrue(File(dir, "app.log").length() < 1_000_000)
            assertEquals(filler, File(dir, "app.log.1").readText())
            assertEquals("middle", File(dir, "app.log.2").readText())
            assertEquals(3, dir.listFiles()!!.size)
        } finally {
            Logging.clear()
            Logging.resetFileLogForTest()
        }
    }

    @Test
    fun `request bodies default to size only and disabling capture clears redacted previews`() {
        val entry = request("https://example.com").copy(
            requestBody = """{"message":"Keep this user@example.com or +1 (415) 555-2671","api_key":"credential"}""",
        )
        try {
            Logging.setFullContentEnabled(false)
            Logging.logRequest(entry, force = true)
            assertNull(Logging.getRequestLogs().single().requestBody)
            assertEquals(entry.requestBody!!.length.toLong(), Logging.getRequestLogs().single().requestBytes)

            Logging.setFullContentEnabled(true)
            Logging.logRequest(entry.copy(), force = true)
            val captured = Logging.getRequestLogs().first().requestBody.orEmpty()
            assertTrue(captured.contains("Keep this"))
            listOf("user@example.com", "555-2671", "credential").forEach {
                assertFalse(captured.contains(it))
            }
            assertFalse(Logging.exportAsText().contains("Keep this"))

            Logging.setFullContentEnabled(false)
            assertTrue(Logging.getRequestLogs().all { it.requestBody == null })
        } finally {
            Logging.setFullContentEnabled(false)
            Logging.clear()
        }
    }

    @Test
    fun `temporary content expires at thirty minutes using the supplied clock`() {
        var now = 1_000L
        val mode = TemporaryLogContent { now }
        assertFalse(mode.isEnabled())
        mode.setEnabled(true)
        now += 30 * 60 * 1000 - 1
        assertTrue(mode.isEnabled())
        now++
        assertFalse(mode.isEnabled())
        assertEquals(0L, mode.remainingMs())
        mode.setEnabled(true)
        assertTrue(mode.isEnabled())
        mode.setEnabled(false)
        assertFalse(mode.isEnabled())
    }

    @Test
    fun `in-memory request and response bodies share a cap, newest kept`() {
        try {
            Logging.clear()
            Logging.setRequestLoggingEnabled(true)
            Logging.setFullContentEnabled(true)
            val bodySize = 600_000
            repeat(10) { i ->
                Logging.logRequest(
                    request("https://example.com/$i").copy(
                        requestBody = if (i % 2 == 0) "\"" + "x".repeat(bodySize - 2) + "\"" else null,
                        responseBody = if (i % 2 == 1) "\"" + "y".repeat(bodySize - 2) + "\"" else null,
                    ),
                )
            }
            val logs = Logging.getRequestLogs()
            assertEquals(10, logs.size)
            // Newest first: the newest bodies that fit the budget stay intact.
            val kept = MAX_IN_MEMORY_BODY_CHARS / bodySize
            logs.take(kept).forEach { assertEquals(bodySize, (it.requestBody ?: it.responseBody)!!.length) }
            // Older ones keep their metadata but lose the body.
            logs.drop(kept).forEach {
                assertEquals(Logging.omittedBodyPlaceholder(bodySize.toLong()), it.requestBody ?: it.responseBody)
            }
            assertEquals("https://example.com/0", logs.last().url)
            assertTrue(logs.sumOf { (it.requestBody?.length ?: 0) + (it.responseBody?.length ?: 0) } <= MAX_IN_MEMORY_BODY_CHARS)
        } finally {
            Logging.setFullContentEnabled(false)
            Logging.clear()
        }
    }

    @Test
    fun `logCrash records a bounded stack on disk and never throws`() {
        val dir = tempFolder.newFolder("logs-crash")
        try {
            Logging.clear()
            Logging.init(dir, LogLevel.INFO)
            Logging.logCrash("CrashHandler", "java.lang.OutOfMemoryError\n" + "at x\n".repeat(50_000))
            val crash = Logging.getTextLogs().single()
            assertEquals(LogLevel.ERROR, crash.level)
            assertTrue(crash.message.startsWith("CRASH"))
            assertTrue(crash.message.contains("OutOfMemoryError"))
            assertTrue(crash.message.length <= 8_100)
            // On disk too, so "copy all logs" carries it after the process died.
            assertTrue(File(dir, "app.log").readText().contains("OutOfMemoryError"))
        } finally {
            Logging.clear()
            Logging.resetFileLogForTest()
        }
    }

    @Test
    fun `filters use categories, severity and case insensitive search`() {
        val filter = LogFilter(LogCategory.COMPRESSION, "  ThReShOlD ")
        val compaction = LogEntry.TextLog(tag = "GenerationDiag", message = "compaction_decision trigger=threshold")
        val tool = compaction.copy(message = "tool_result threshold", level = LogLevel.ERROR)
        assertEquals(LogCategory.COMPRESSION, compaction.category)
        assertEquals(LogCategory.TOOL, tool.category)
        assertEquals(LogCategory.HTTP, request("https://example.com").category)
        assertTrue(filter.matches(compaction))
        assertTrue(filter.matches(Logging.format(compaction)))
        assertTrue(filter.matches("12-03 10:12:33.001 INFO [GenerationDiag] compaction threshold"))
        assertFalse(filter.matches(tool))
        assertFalse(filter.matches("12-03 10:12:33.001 INFO [Other] compaction category=compression threshold"))
        assertFalse(filter.matches("12-03 10:12:33.001 INFO [GenerationDiag] compaction idle"))
        assertTrue(LogFilter(LogCategory.ERROR).matches(tool))
        assertTrue(LogFilter(LogCategory.ERROR).matches(Logging.format(tool)))
        assertTrue(LogFilter(LogCategory.SYSTEM).matches("unformatted legacy text"))
    }

    @Test
    fun `filtered zip includes historical and current categories and masks contacts and keys`() {
        val dir = tempFolder.newFolder("zip")
        val secrets = listOf("test@example.org", "+1 (415) 555-2671", "sk-123456789abcdef")
        try {
            File(dir, "app.log").writeText(
                "12-03 10:12:33.001 INFO [MCP] endpoint legacy ${secrets.joinToString(" ")}\n",
            )
            Logging.init(dir)
            Logging.log("MCP", "endpoint live ${secrets.joinToString(" ")}")
            Logging.log("Auth", "endpoint excluded-category")
            Logging.log("MCP", "excluded-search")
            Logging.setFullContentEnabled(true)
            Logging.logRequest(
                request("https://example.org").copy(responseBody = """{"text":"PREVIEW_ONLY"}"""),
                force = true,
            )
            val archive = ByteArrayOutputStream()
            Logging.writeLogZip(archive, "logs.txt", LogFilter(LogCategory.MCP, "endpoint"))
            ZipInputStream(ByteArrayInputStream(archive.toByteArray())).use { zip ->
                assertEquals("logs.txt", zip.nextEntry.name)
                val text = zip.readBytes().decodeToString()
                assertTrue(text.contains("endpoint legacy"))
                assertTrue(text.contains("category=mcp endpoint live"))
                assertTrue(text.contains("[REDACTED]"))
                (secrets + listOf("excluded-category", "excluded-search", "PREVIEW_ONLY")).forEach {
                    assertFalse(text.contains(it))
                }
                assertNull(zip.nextEntry)
            }
            assertFalse(Logging.exportAsText().contains("PREVIEW_ONLY"))
            assertFalse(File(dir, "app.log").readText().contains("PREVIEW_ONLY"))
            secrets.forEach { secret ->
                assertFalse(Logging.getTextLogs().any { it.message.contains(secret) })
                assertFalse(Logging.exportAsText().contains(secret))
            }
        } finally {
            Logging.setFullContentEnabled(false)
            Logging.clear()
            Logging.resetFileLogForTest()
        }
    }

    @Test
    fun `in-memory ring keeps only the newest 300 entries`() {
        try {
            Logging.clear()
            repeat(350) { Logging.log("System", "entry=$it") }
            val logs = Logging.getTextLogs()
            assertEquals(300, logs.size)
            assertEquals("entry=349", logs.first().message)
            assertEquals("entry=50", logs.last().message)
        } finally {
            Logging.clear()
        }
    }

    private fun request(url: String) = LogEntry.RequestLog(tag = "HTTP", url = url, method = "GET")
}
