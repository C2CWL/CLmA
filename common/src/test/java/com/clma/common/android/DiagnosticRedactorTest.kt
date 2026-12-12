package com.clma.common.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiagnosticRedactorTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `all non-allowlisted header values are hidden regardless of casing`() {
        val headers = DiagnosticRedactor.headers(mapOf(
            "Authorization" to "Bearer tiny",
            "X-Custom-Secret" to "private",
            "Set-Cookie" to "session=private",
            "Content-Type" to "application/json",
        ))
        assertEquals("application/json", headers["Content-Type"])
        assertTrue(headers.filterKeys { it != "Content-Type" }.values.all { it == "[REDACTED]" })
    }

    @Test
    fun `url removes user info fragment and every query value including encoded names`() {
        val value = DiagnosticRedactor.url("https://alice:pass@example.com/v1?api%5Fkey=hidden&custom=private#token")
        listOf("alice", "pass", "hidden", "private", "#token").forEach { assertFalse(value.contains(it)) }
        assertTrue(value.contains("example.com/v1"))
        assertEquals("[URL omitted]", DiagnosticRedactor.url("not a URL"))
    }

    @Test
    fun `nested JSON credentials and private fields are removed before previews`() {
        val value = DiagnosticRedactor.body("""{"api_key":"hidden","nested":[{"Password":"private","set-cookie":"session=abc","email":"pii@example.com","ok":2}],"text":"Bearer abc"}""")
        listOf("hidden", "private", "pii@example.com", "Bearer abc", "session=abc").forEach { assertFalse(value.contains(it)) }
        assertTrue(value.contains(""""ok": 2""") || value.contains(""""ok":2"""))
        assertEquals("[Non-JSON body omitted]", DiagnosticRedactor.body("{\"api_key\":\"truncated"))
        assertEquals("password=[REDACTED]", DiagnosticRedactor.body("password=plaintext"))
    }

    @Test
    fun `text redaction covers quoted assignments short bearer and key patterns`() {
        val value = DiagnosticRedactor.text("""password="two words" Authorization: Bearer abc sk-1234567890 token=xyz""")
        listOf("two words", "Bearer abc", "sk-1234567890", "xyz").forEach { assertFalse(value.contains(it)) }
    }

    @Test
    fun `free text contacts private keys and provider tokens are masked`() {
        val privateKey = "-----BEGIN PRIVATE KEY-----\nkey material\n-----END PRIVATE KEY-----"
        val values = listOf("name+log@example.test", "+1 (415) 555-2671", "联系电话13800138000", privateKey, "ghp_" + "x".repeat(36))
        val masked = DiagnosticRedactor.text(values.joinToString("\n"))
        assertFalse(masked.contains("13800138000"))
        assertFalse(masked.contains("key material"))
        values.forEach { assertFalse(masked.contains(it)) }
        val url = DiagnosticRedactor.url("https://example.com/name%40example.test/+14155552671")
        assertFalse(url.contains("name"))
        assertFalse(url.contains("4155552671"))
    }

    @Test
    fun `fast prechecks leave ordinary log lines untouched`() {
        val line = "12-12 18:32:45.123 INFO input_tokens=456 token_refresh=success keep-me"
        assertEquals(line, DiagnosticRedactor.text(line))
    }

    @Test
    fun `numeric colon tokens are still masked through the fast precheck`() {
        val token = "12345678:" + "a".repeat(40)
        assertFalse(DiagnosticRedactor.text("ticket $token").contains(token))
    }

    @Test
    fun `typed diagnostic counters and refresh outcomes survive text redaction`() {
        val metrics = "input_tokens=456 cache_hit_tokens=unreported before_estimated_tokens=10000 " +
            "after_estimated_tokens=352 token_refresh=success"
        assertEquals(metrics, DiagnosticRedactor.text(metrics))
        assertEquals("access_token=[REDACTED]", DiagnosticRedactor.text("access_token=short-secret"))
        assertFalse(DiagnosticRedactor.text("contact +44 20 7946 0958").contains("7946"))
    }

    @Test
    fun `memory disk and exported logs use the same redacted boundary`() {
        val dir = temporaryFolder.newFolder()
        try {
            Logging.init(dir)
            Logging.logRequest(LogEntry.RequestLog(
                tag = "HTTP",
                method = "POST",
                url = "https://example.com?key=url-secret",
                requestHeaders = mapOf("x-api-key" to "header-secret"),
                responseHeaders = mapOf("Set-Cookie" to "cookie-secret"),
                requestBody = """{"password":"body-secret"}""",
                error = "Bearer error-secret",
            ), force = true)
            Logging.log("Test", "password=text-secret")
            val memory = Logging.getRecentLogs().toString()
            val disk = File(dir, "app.log").readText()
            val exported = Logging.exportAsText()
            listOf(memory, disk, exported).forEach { output ->
                listOf("url-secret", "header-secret", "cookie-secret", "body-secret", "error-secret", "text-secret")
                    .forEach { assertFalse(output.contains(it)) }
            }
            assertFalse(disk.contains("requestBody"))
        } finally {
            Logging.clear()
            Logging.resetFileLogForTest()
        }
    }
}
