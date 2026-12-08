package com.clma.ai.provider.providers.openai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import com.clma.ai.provider.Modality
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.ModelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterModelParseTest {
    private val imageToolModel = """
        {
          "id": "google/gemini-2.5-flash-image",
          "name": "Gemini 2.5 Flash Image",
          "context_length": 1048576,
          "architecture": {
            "input_modalities": ["image", "text"],
            "output_modalities": ["image", "text"]
          },
          "supported_parameters": ["tools", "tool_choice", "reasoning"],
          "pricing": { "prompt": "0.0000003", "completion": "0.0000025" }
        }
    """.trimIndent()

    @Test
    fun parses_image_tool_reasoning_and_pricing() {
        val obj = Json.parseToJsonElement(imageToolModel).jsonObject
        val m = openRouterModelFromJson(obj)!!
        assertEquals("google/gemini-2.5-flash-image", m.modelId)
        assertEquals("Gemini 2.5 Flash Image", m.displayName)
        assertEquals(ModelType.IMAGE, m.type)
        assertTrue(Modality.IMAGE in m.outputModalities)
        assertTrue(Modality.IMAGE in m.inputModalities)
        assertTrue(ModelAbility.TOOL in m.abilities)
        assertTrue(ModelAbility.REASONING in m.abilities)
        assertEquals(1048576, m.advertisedContextLength)
        assertEquals(0.0000003, m.pricePromptPerToken!!, 1e-12)
    }

    @Test
    fun preserves_advertised_video_and_audio_input() {
        val json = """
            {"id":"x/video","name":"Video Model",
             "architecture":{"input_modalities":["text","image","audio","video"]}}
        """.trimIndent()
        val model = openRouterModelFromJson(Json.parseToJsonElement(json).jsonObject)!!
        assertEquals(listOf(Modality.TEXT, Modality.IMAGE, Modality.AUDIO, Modality.VIDEO), model.inputModalities)
    }

    @Test
    fun text_only_model_has_no_image_or_tool() {
        val json = """
            {"id":"x/text-only","name":"Text Only",
             "architecture":{"input_modalities":["text"],"output_modalities":["text"]},
             "supported_parameters":["max_tokens","temperature"]}
        """.trimIndent()
        val m = openRouterModelFromJson(Json.parseToJsonElement(json).jsonObject)!!
        assertEquals(ModelType.CHAT, m.type)
        assertTrue(Modality.IMAGE !in m.outputModalities)
        assertTrue(ModelAbility.TOOL !in m.abilities)
    }
}
