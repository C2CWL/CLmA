package com.clma.ai.provider.providers.openai

import com.clma.ai.provider.CustomBody
import com.clma.ai.provider.CustomHeader
import com.clma.ai.provider.Model
import com.clma.ai.provider.NativeResponsesCompactionRequest
import com.clma.ai.provider.NativeResponsesContext
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.nativeResponsesCompactionRoute
import com.clma.ai.ui.UIMessage
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class NativeResponsesCompactionTest {
    private val official = ProviderSetting.OpenAI(
        baseUrl = "https://api.openai.com/v1/", useResponseApi = true, apiKey = "fake-test-key",
    )
    private val params = TextGenerationParams(model = Model(modelId = "gpt-6.2"), nativeResponsesCacheLayout = true)
    private val output = """[{"type":"message","role":"user","content":[{"type":"input_text","text":"retained"}]},{"type":"compaction","id":"cmp_1","encrypted_content":"fake-opaque-state","future_field":{"value":1}}]"""

    @Test
    fun `compact once and replay the entire saved window before the recent tail`() = runBlocking {
        val requests = mutableListOf<Request>()
        val api = ResponseAPI(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"object":"response.compaction","output":$output,"usage":{"input_tokens":200,"output_tokens":20,"total_tokens":220}}"""
                    .toResponseBody("application/json".toMediaType()))
                .build()
        }.build())
        val compacted = api.compactResponses(official, listOf(
            UIMessage.system("Keep decisions"), UIMessage.user("old history"), UIMessage.assistant("old reply"),
        ), params)
        val compactRequest = requests.single()
        assertEquals("POST", compactRequest.method)
        assertEquals("https://api.openai.com/v1/responses/compact", compactRequest.url.toString())
        assertSame(NativeResponsesCompactionRequest, compactRequest.tag(NativeResponsesCompactionRequest::class.java))
        val wire = Json.parseToJsonElement(Buffer().apply { compactRequest.body!!.writeTo(this) }.readUtf8()).jsonObject
        assertEquals("gpt-6.2", wire.getValue("model").jsonPrimitive.content)
        assertEquals("Keep decisions", wire.getValue("instructions").jsonPrimitive.content)
        assertEquals(2, wire.getValue("input").jsonArray.size)
        assertEquals(200, compacted.usage?.promptTokens)
        val codec = NativeResponsesContext.serializer()
        val restored = Json.decodeFromString(codec, Json.encodeToString(codec, compacted.context))
        val marker = UIMessage.user("").copy(parts = emptyList(), isSynthetic = true, nativeResponsesContext = restored)
        val history = listOf(UIMessage.system("Current policy"), marker, UIMessage.user("New user turn"))
        for (stream in listOf(false, true)) {
            val request = api.buildRequestBody(official, history, params, stream)
            val items = request.getValue("input").jsonArray
            assertEquals(Json.parseToJsonElement(output).jsonArray.toList(), items.dropLast(1))
            assertEquals("New user turn", items.last().jsonObject.getValue("content").jsonPrimitive.content)
            assertEquals("Current policy", request.getValue("instructions").jsonPrimitive.content)
        }
        assertFalse(restored.toString().contains("fake-opaque-state"))
    }

    @Test
    fun `reject missing and malformed encrypted state`() {
        for (body in listOf("{}", """{"output":[]}""", """{"output":[$output]}""",
            """{"output":[{"type":"compaction","encrypted_content":1}]}""",
            """{"output":[{"type":"compaction","encrypted_content":" "}]}""")) {
            assertThrows(IOException::class.java) { parseNativeCompactionItems(Json.parseToJsonElement(body).jsonObject) }
        }
    }

    @Test
    fun `only the original official project key and model can replay saved state`() {
        val route = checkNotNull(official.nativeResponsesCompactionRoute(params))
        val saved = NativeResponsesContext(official.id, params.model.modelId, route, Json.parseToJsonElement(output).jsonArray)
        val marker = UIMessage.user("").copy(nativeResponsesContext = saved)
        assertNull(official.copy(apiKey = "first, second").nativeResponsesCompactionRoute(params))
        assertNull(official.copy(useResponseApi = false).nativeResponsesCompactionRoute(params))
        assertNull(official.copy(baseUrl = "https://relay.example/v1").nativeResponsesCompactionRoute(params))
        val project = params.copy(customHeaders = listOf(CustomHeader("OpenAI-Project", "another-project")))
        assertNotEquals(route, official.nativeResponsesCompactionRoute(project))
        val api = ResponseAPI(OkHttpClient())
        for ((provider, attempt) in listOf(
            official.copy(apiKey = "different-key") to params,
            ProviderSetting.OpenAI(useResponseApi = true, apiKey = official.apiKey) to params,
            official to project,
            official to params.copy(model = Model(modelId = "another-model")),
            official to params.copy(customBody = listOf(CustomBody("input", JsonPrimitive("override")))),
        )) {
            assertThrows(IllegalStateException::class.java) { api.buildRequestBody(provider, listOf(marker), attempt, false) }
        }
    }
}
