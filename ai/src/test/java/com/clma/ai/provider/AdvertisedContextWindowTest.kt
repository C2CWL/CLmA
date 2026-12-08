package com.clma.ai.provider

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdvertisedContextWindowTest {
    @Test fun `only recognized positive total window fields are imported`() {
        assertEquals(256_000, parse("""{"context_length":256000}"""))
        assertEquals(64_000, parse("""{"context_length":{},"contextWindow":"64000"}"""))
        assertNull(parse("""{"context_length":0,"max_tokens":4096,"inputTokenLimit":50000}"""))
    }

    @Test fun `refreshing exact ids preserves manual overrides`() {
        val saved = Model(modelId = "relay/gpt", contextLength = 32_000)
        val result = listOf(saved).withRefreshedContextWindows(
            listOf(Model(modelId = "relay/gpt", advertisedContextLength = 64_000)),
        )
        assertEquals(listOf(saved.copy(advertisedContextLength = 64_000)), result)
    }

    private fun parse(raw: String) =
        Json.parseToJsonElement(raw).jsonObject.compatibleAdvertisedContextWindow()
}
