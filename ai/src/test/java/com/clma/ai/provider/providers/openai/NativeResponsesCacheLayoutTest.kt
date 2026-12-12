package com.clma.ai.provider.providers.openai

import com.clma.ai.provider.CustomBody
import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.supportsNativeResponsesCacheLayout
import com.clma.ai.ui.UIMessage
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeResponsesCacheLayoutTest {
    private val api = ResponseAPI(OkHttpClient())
    private val official = ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1/", useResponseApi = true)
    private val model = Model(modelId = "gpt-6.2")

    private fun references(text: String) =
        UIMessage.system(text).copy(isSynthetic = true, isResponseTurnReference = true)

    private val history = listOf(
        UIMessage.system("Trusted policy and assistant instructions"),
        UIMessage.user("first user request"),
        UIMessage.assistant("first reply"),
    )

    @Test
    fun `same input prefix survives memory appearing and changing on the next turn`() {
        val params = TextGenerationParams(model = model, nativeResponsesCacheLayout = true)
        val initial = api.buildRequestBody(official, history, params, stream = false)
        val first = api.buildRequestBody(official, history + references("memory v1"), params, stream = true)
        val next = api.buildRequestBody(official, history + UIMessage.user("next request") + references("memory v2"), params, stream = true)
        val prefix = initial.getValue("input").jsonArray
        assertNull(initial["instructions"])
        assertEquals(prefix, first.getValue("input").jsonArray)
        assertEquals(prefix.toList(), next.getValue("input").jsonArray.take(prefix.size))
        assertEquals("developer", prefix.first().jsonObject.getValue("role").jsonPrimitive.content)
        assertEquals("Trusted policy and assistant instructions", prefix.first().jsonObject.getValue("content").jsonPrimitive.content)
        assertEquals("memory v1", first.getValue("instructions").jsonPrimitive.content)
        assertEquals("memory v2", next.getValue("instructions").jsonPrimitive.content)
    }

    @Test
    fun `older models and unknown gateways keep all instructions in the legacy request`() {
        val proxy = official.copy(baseUrl = "https://relay.example/v1")
        val older = model.copy(modelId = "gpt-6.1")
        for ((provider, usedModel) in listOf(proxy to model, official to older)) {
            val body = api.buildRequestBody(
                provider, history + references("turn memory"),
                TextGenerationParams(model = usedModel, nativeResponsesCacheLayout = true), stream = true,
            )
            assertEquals("Trusted policy and assistant instructions\nturn memory", body.getValue("instructions").jsonPrimitive.content)
            assertEquals("user", body.getValue("input").jsonArray.first().jsonObject.getValue("role").jsonPrimitive.content)
        }
    }

    @Test
    fun `rejects wire overrides and does not infer support from relay model names`() {
        assertTrue(supportsNativeResponsesCacheLayout(official, "gpt-6.2-2026-12-04"))
        assertFalse(supportsNativeResponsesCacheLayout(official, "gpt-6.1"))
        assertFalse(supportsNativeResponsesCacheLayout(official.copy(baseUrl = "https://api.openai.com.example/v1"), model.modelId))
        assertFalse(supportsNativeResponsesCacheLayout(official.copy(useResponseApi = false), model.modelId))
        assertFalse(supportsNativeResponsesCacheLayout(official, model.modelId, listOf(CustomBody("model", JsonPrimitive("gpt-6.1")))))
    }

    @Test
    fun `trusted relay opts into the native layout without changing the cached prefix`() {
        val relay = official.copy(
            baseUrl = "https://relay.example:8443/codex/v1",
            nativeResponsesCacheLayout = true,
        )
        assertTrue(supportsNativeResponsesCacheLayout(relay, "gpt-6.3-astra"))
        val params = TextGenerationParams(model = model, nativeResponsesCacheLayout = true)
        val first = api.buildRequestBody(relay, history + references("memory v1"), params, stream = true)
        val next = api.buildRequestBody(
            relay, history + UIMessage.user("next request") + references("memory v2"), params, stream = true,
        )
        val prefix = first.getValue("input").jsonArray
        assertEquals("developer", prefix.first().jsonObject.getValue("role").jsonPrimitive.content)
        assertEquals("Trusted policy and assistant instructions", prefix.first().jsonObject.getValue("content").jsonPrimitive.content)
        assertEquals(prefix.toList(), next.getValue("input").jsonArray.take(prefix.size))
        assertEquals("memory v1", first.getValue("instructions").jsonPrimitive.content)
        assertEquals("memory v2", next.getValue("instructions").jsonPrimitive.content)
    }

    @Test
    fun `relay opt-in still rejects older models, insecure hosts, and wire overrides`() {
        val relay = official.copy(
            baseUrl = "https://relay.example:8443/codex/v1",
            nativeResponsesCacheLayout = true,
        )
        assertFalse(supportsNativeResponsesCacheLayout(relay, "gpt-6.1"))
        assertFalse(supportsNativeResponsesCacheLayout(relay.copy(useResponseApi = false), model.modelId))
        assertFalse(supportsNativeResponsesCacheLayout(relay.copy(baseUrl = "http://relay.example:8443/codex/v1"), model.modelId))
        assertFalse(supportsNativeResponsesCacheLayout(relay, model.modelId, listOf(CustomBody("instructions", JsonPrimitive("override")))))
        assertFalse(supportsNativeResponsesCacheLayout(official.copy(baseUrl = "https://relay.example/v1"), model.modelId))
    }
}
