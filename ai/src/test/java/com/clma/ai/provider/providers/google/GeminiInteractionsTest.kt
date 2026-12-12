package com.clma.ai.provider.providers.google

import com.clma.ai.core.MessageRole
import com.clma.ai.core.Tool
import com.clma.ai.provider.CustomBody
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.util.json
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiInteractionsTest {
    private val model = Model(modelId = "gemini-4-hydrogen", abilities = listOf(ModelAbility.TOOL))
    private val params = TextGenerationParams(model = model)
    private val provider = ProviderSetting.Google(apiKey = "offline-fixture", useInteractionsApi = true)
    private val user = UIMessage.user("Hello")

    @Test
    fun `opt in uses native path and privacy default`() = runBlocking {
        val captured = mutableListOf<okhttp3.Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            captured += chain.request()
            fixture(chain.request(), """
                {"id":"","status":"completed","steps":[{"type":"model_output","content":[{"type":"text","text":"Hi"}]}],
                 "usage":{"total_input_tokens":10,"total_output_tokens":2,"total_thought_tokens":3,"total_tokens":15}}
            """.trimIndent(), "application/json")
        }.build()

        assertFalse(ProviderSetting.Google().useInteractionsApi)
        val result = GoogleProvider(client).generateText(provider, listOf(user), params)
        val request = captured.single()
        assertEquals("/v1beta/interactions", request.url.encodedPath)
        assertEquals("offline-fixture", request.header("x-goog-api-key"))
        assertEquals("2026-05-20", request.header("Api-Revision"))
        val body = Buffer()
        request.body!!.writeTo(body)
        val payload = json.parseToJsonElement(body.readUtf8()).jsonObject
        assertEquals(model.modelId, payload.getValue("model").jsonPrimitive.content)
        assertFalse(payload.getValue("store").jsonPrimitive.boolean)
        assertFalse(payload.getValue("stream").jsonPrimitive.boolean)
        assertFalse("previous_interaction_id" in payload)
        assertEquals("Hello", payload.getValue("input").jsonArray.single().jsonObject
            .getValue("content").jsonArray.single().jsonObject.getValue("text").jsonPrimitive.content)
        assertEquals("Hi", result.message.toText())
        assertEquals(5, result.usage?.completionTokens)
        assertEquals("stop", result.finishReason)
    }

    @Test
    fun `streams text and maps a terminal usage event through the Google provider`() = runBlocking {
        val sse = listOf(
            """{"event_type":"interaction.created","interaction":{"status":"in_progress"}}""",
            """{"event_type":"step.start","index":0,"step":{"type":"model_output"}}""",
            """{"event_type":"step.delta","index":0,"delta":{"type":"text","text":"he"}}""",
            """{"event_type":"step.delta","index":0,"delta":{"type":"text","text":"llo"}}""",
            """{"event_type":"step.stop","index":0}""",
            """{"event_type":"interaction.completed","interaction":{"status":"completed","usage":{"total_tokens":13}}}""",
        ).joinToString("") { "data: $it\n\n" }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            fixture(chain.request(), sse, "text/event-stream")
        }.build()

        val chunks = GoogleProvider(client).streamText(provider, listOf(user), params).toList()
        assertEquals("hello", chunks.filterIsInstance<StreamChunk.TextDelta>().joinToString("") { it.text })
        assertEquals(13, chunks.filterIsInstance<StreamChunk.Usage>().single().usage.totalTokens)
        assertEquals("stop", (chunks.last() as StreamChunk.Finish).finishReason)
    }

    @Test
    fun `replays signed thought and matching tool result without server state`() {
        val call = parseInteractionsResult(json.parseToJsonElement("""
            {"status":"requires_action","steps":[{"type":"thought","signature":"encrypted-thought"},
            {"type":"function_call","id":"id1","name":"weather","arguments":{"city":"Kunming"}}]}
        """).jsonObject, params).message
        val executed = call.copy(parts = call.parts.map {
            if (it is UIMessagePart.Tool) it.copy(output = listOf(UIMessagePart.Text("sunny"))) else it
        })
        val tool = Tool(name = "weather", description = "Gets weather", execute = { emptyList() })
        val result = buildInteractionsBody(listOf(user, executed), params.copy(tools = listOf(tool)), true)
        val steps = result.getValue("input").jsonArray.map { it.jsonObject }
        assertEquals(listOf("user_input", "thought", "function_call", "function_result"),
            steps.map { it.getValue("type").jsonPrimitive.content })
        assertEquals("encrypted-thought", steps[1].getValue("signature").jsonPrimitive.content)
        assertEquals("id1", steps[3].getValue("call_id").jsonPrimitive.content)
        assertFalse(result.getValue("store").jsonPrimitive.boolean)
        assertEquals("weather", result.getValue("tools").jsonArray.single().jsonObject.getValue("name").jsonPrimitive.content)
    }

    @Test
    fun `does not surface a tool call until validated terminal status`() {
        val decoder = InteractionsDecoder()
        fun feed(s: String) = decoder.accept(null, json.parseToJsonElement(s).jsonObject)
        feed("""{"event_type":"step.start","index":0,"step":{"type":"function_call","id":"call-1","name":"weather","arguments":{}}}""")
        feed("""{"event_type":"step.delta","index":0,"delta":{"type":"arguments_delta","arguments":"{\"city\":"}}""")
        feed("""{"event_type":"step.delta","index":0,"delta":{"type":"arguments_delta","arguments":"\"KM\"}"}}""")
        assertTrue(feed("""{"event_type":"step.stop","index":0}""").isEmpty())
        val output = feed("""{"event_type":"interaction.completed","interaction":{"status":"requires_action"}}""")
        assertEquals("""{"city":"KM"}""", output.filterIsInstance<StreamChunk.ToolCallDelta>().single().inputDelta)
    }

    @Test
    fun `rejects storage overrides and unsupported attachments`() {
        assertThrows(IllegalArgumentException::class.java) {
            buildInteractionsBody(listOf(user), params.copy(customBody = listOf(
                CustomBody("store", JsonPrimitive(true)),
            )), false)
        }
        assertThrows(IllegalStateException::class.java) {
            buildInteractionsBody(listOf(UIMessage(role = MessageRole.USER, parts = listOf(
                UIMessagePart.Image("https://example.invalid/image.png"),
            ))), params, false)
        }
    }

    private fun fixture(request: okhttp3.Request, body: String, mime: String) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .header("Content-Type", mime)
        .body(body.toResponseBody(mime.toMediaType()))
        .build()
}
