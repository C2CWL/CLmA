package com.clma.ai.provider.providers.openai

import com.clma.ai.core.TokenUsage
import com.clma.ai.provider.PromptCacheDiagnosticPurpose
import com.clma.ai.provider.PromptCacheSystemSection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstTurnCacheDiagnosticsTest {
    private var tick = 1000L
    private val tracker = PromptCachePrefixTracker { tick }
    private val firstBody = """{"model":"x","messages":[{"role":"system","content":"private head"},{"role":"user","content":"private question"}],"tools":[{"type":"function","function":{"name":"private tool"}}],"prompt_cache_key":"private key"}"""

    private fun record(
        session: String,
        body: String = firstBody,
        opening: Boolean? = true,
        provider: String = "p",
        endpoint: String = "e",
        responses: Boolean = false,
        memory: String = "private memory",
    ) = tracker.record(
        session, provider, endpoint, Json.parseToJsonElement(body).jsonObject,
        PromptCacheDiagnosticPurpose.CHAT,
        mapOf(PromptCacheSystemSection.ASSISTANT to "private assistant", PromptCacheSystemSection.MEMORY to memory),
        if (responses) PromptCacheRequestLayout.RESPONSES else PromptCacheRequestLayout.CHAT_COMPLETIONS,
        firstTurn = opening,
    )

    @Test
    fun `two independent openers compare wire structure without exposing their content`() {
        val first = record("secret session a")
        assertTrue(first.fields.contains("firstChatStage=opening_turn firstRef=none"))
        tick += 750
        val second = record(
            "secret session b",
            firstBody.replace("private head", "different private head")
                .replace("private tool", "different private tool")
                .replace("private key", "different private key"),
            memory = "different private memory",
        )
        assertEquals(second.id, second.series)
        assertTrue(second.fields.contains("previous=none"))
        assertTrue(second.fields.contains("firstRef=${first.id} "))
        assertTrue(second.fields.contains("firstRefAgeMs=750"))
        assertTrue(second.fields.contains("wireUsers=1 wireAssistants=0"))
        assertTrue(second.fields.contains("wireTools=1 "))
        assertTrue(second.fields.contains("firstRefLeadingSystemChanged=true"))
        assertTrue(second.fields.contains("firstRefSystemInputsChanged=memory"))
        assertTrue(second.fields.contains("firstRefToolsChanged=true"))
        assertTrue(second.fields.contains("firstRefOptionFields=prompt_cache_key"))
        assertTrue(second.fields.contains("firstRefCommonWireItems=0 firstRefFirstWireChange=0"))
        assertFalse(second.fields.contains("private"))
        assertFalse(second.fields.contains("secret session"))
    }

    @Test
    fun `continuations and first seen existing chats do not replace a fresh opener reference`() {
        val opening = record("one")
        assertFalse(record("one", firstBody.replace("private question", "follow-up"), opening = false).fields.contains("firstRef="))
        val existing = record("two", firstBody.replace("private head", "resumed chat"), opening = false)
        assertTrue(existing.fields.contains("firstChatStage=first_seen_not_opening firstRef=none"))
        val next = record("three")
        assertTrue(next.fields.contains("firstRef=${opening.id} "))
        assertTrue(next.fields.contains("firstRefCommonWireItems=2 firstRefFirstWireChange=none"))
    }

    @Test
    fun `does not compare different endpoints models providers or wire protocols`() {
        record("one")
        for (sample in listOf(
            record("two", endpoint = "elsewhere"),
            record("three", provider = "other"),
            record("four", body = firstBody.replace("\"x\"", "\"y\"")),
            record("five", body = """{"model":"x","input":"same input"}""", responses = true),
            record("six", opening = null),
        )) {
            assertTrue(sample.fields.contains("firstRef=none"))
        }
    }

    @Test
    fun `responses reports changed instructions separately from input prefix`() {
        val a = """{"model":"x","instructions":"memory one","input":[{"role":"developer","content":"policy"},{"role":"user","content":"same"}]}"""
        val first = record("one", a, responses = true)
        val second = record("two", a.replace("memory one", "memory two"), responses = true)
        assertTrue(second.fields.contains("firstRef=${first.id} "))
        assertTrue(second.fields.contains("firstRefInstructionsChanged=true"))
        assertTrue(second.fields.contains("firstRefLeadingSystemChanged=false"))
        assertTrue(second.fields.contains("firstRefCommonWireItems=2 firstRefFirstWireChange=none"))
        assertFalse(second.fields.contains("memory two"))
    }

    @Test
    fun `coverage distinguishes zero from a missing provider cache field`() {
        val usage = TokenUsage(promptTokens = 40_477, completionTokens = 100, cachedTokens = 1_152, cachedTokensReported = true)
        assertTrue(formatCacheUsage(usage).contains("cacheCoveragePct=2.8 output=100"))
        assertTrue(formatCacheUsage(usage.copy(cachedTokens = 0)).contains("cacheCoveragePct=0.0"))
        assertTrue(formatCacheUsage(usage.copy(cachedTokensReported = false)).contains("cacheCoveragePct=unreported"))
    }
}
