package com.clma.ai.provider.providers.openai

import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.common.android.Logging
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponseApiCacheDiagnosticsTest {
    private val provider = ProviderSetting.OpenAI(apiKey = "fake", baseUrl = "https://example.test/v1")
    private val params = TextGenerationParams(model = Model(modelId = "test", displayName = "test"))
    private val messages = listOf(UIMessage.user("private wire content"))

    @After
    fun disableDiagnostics() {
        PromptCacheDiagnostics.setEnabled(false)
    }

    @Test
    fun `nonstreaming pairs the request with provider usage when enabled`() = runBlocking {
        val api = mockApi("application/json", reply)
        val before = diagnosticLogs()
        PromptCacheDiagnostics.setEnabled(false)
        assertEquals(0, api.generateText(provider, messages, params).usage?.cachedTokens)
        assertEquals(before, diagnosticLogs())

        PromptCacheDiagnostics.setEnabled(true)
        assertEquals(0, api.generateText(provider, messages, params).usage?.cachedTokens)
        assertSample(diagnosticLogs().filterNot { it in before }, streaming = false)
    }

    @Test
    fun `streaming pairs terminal usage with the request`() = runBlocking {
        val api = mockApi("text/event-stream", "data: {\"type\":\"response.completed\",\"response\":$reply}\n\n")
        val before = diagnosticLogs()
        PromptCacheDiagnostics.setEnabled(true)
        val chunks = withTimeout(5_000) { api.streamText(provider, messages, params).toList() }
        assertEquals(0, chunks.filterIsInstance<StreamChunk.Usage>().single().usage.cachedTokens)
        assertSample(diagnosticLogs().filterNot { it in before }, streaming = true)
    }

    private fun assertSample(logs: List<String>, streaming: Boolean) {
        val request = logs.single { "layout=responses" in it }
        assertTrue(request.contains("stream=$streaming"))
        assertTrue(request.contains("messages=1"))
        assertTrue(logs.none { it.contains("private wire content") })
        val requestId = request.substringBefore(' ')
        assertEquals(
            "$requestId input=10 cacheHit=0 cacheMiss=unreported cacheCoveragePct=0.0 output=1 cacheWrite=unreported",
            logs.single { "cacheHit=" in it },
        )
    }

    private fun diagnosticLogs() = Logging.getTextLogs().filter { it.tag == "PromptCachePrefix" }.map { it.message }

    private fun mockApi(contentType: String, body: String): ResponseAPI = ResponseAPI(
        OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody(contentType.toMediaType()))
                .build()
        }.build(),
    )

    private companion object {
        val reply = """{"id":"test","status":"completed","output":[],"usage":{"input_tokens":10,"output_tokens":1,"total_tokens":11,"input_tokens_details":{"cached_tokens":0}}}"""
    }
}
