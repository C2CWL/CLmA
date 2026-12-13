package com.clma.ai.registry

import com.clma.ai.provider.Modality
import com.clma.ai.provider.ModelAbility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRegistryTest {
    @Test
    fun testGPT5() {
        assertTrue(ModelRegistry.GPT_5.match("gpt-5"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-5-chat"))
        assertTrue(ModelRegistry.GPT_5.match("gpt-5-mini"))
        assertFalse(ModelRegistry.GPT_5.match("deepseek-v3"))
        assertFalse(ModelRegistry.GPT_5.match("gemini-2.0-flash"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-5.1"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-4o"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-5.0"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-6"))
    }

    @Test
    fun testGpt63AstraMultimodalDefaults() {
        for (id in listOf("gpt-6.3-astra", "gpt-6.3-a", "chatgpt-6.3-a")) {
            assertEquals(
                listOf(Modality.TEXT, Modality.IMAGE, Modality.AUDIO, Modality.VIDEO),
                ModelRegistry.MODEL_INPUT_MODALITIES.getData(id)
            )
            assertEquals(
                listOf(Modality.TEXT),
                ModelRegistry.MODEL_OUTPUT_MODALITIES.getData(id)
            )
            assertEquals(
                listOf(ModelAbility.TOOL, ModelAbility.REASONING),
                ModelRegistry.MODEL_ABILITIES.getData(id)
            )
        }
    }

    @Test
    fun testBroadFamilyFallbacks() {
        data class Case(
            val id: String,
            val input: List<Modality>,
            val output: List<Modality>,
            val abilities: List<ModelAbility>,
        )

        val multimodal = listOf(Modality.TEXT, Modality.IMAGE, Modality.AUDIO, Modality.VIDEO)
        val vision = listOf(Modality.TEXT, Modality.IMAGE)
        val text = listOf(Modality.TEXT)
        val toolReasoning = listOf(ModelAbility.TOOL, ModelAbility.REASONING)

        listOf(
            Case("gemini-4-carbon", multimodal, text, toolReasoning),
            Case("claude-fable-5", vision, text, toolReasoning),
            Case("qwen-plus", text, text, toolReasoning),
            Case("qwen-omni-turbo", multimodal, text, toolReasoning),
            Case("llama-3.2-11b-vision-instruct", vision, text, listOf(ModelAbility.TOOL)),
            Case("mistral-large-latest", text, text, listOf(ModelAbility.TOOL)),
            Case("gpt-image-2", vision, vision, emptyList()),
        ).forEach { case ->
            assertEquals(case.input, ModelRegistry.MODEL_INPUT_MODALITIES.getData(case.id))
            assertEquals(case.output, ModelRegistry.MODEL_OUTPUT_MODALITIES.getData(case.id))
            assertEquals(case.abilities, ModelRegistry.MODEL_ABILITIES.getData(case.id))
        }
    }

    @Test
    fun testGemini25() {
        assertTrue(ModelRegistry.GEMINI_LATEST.match("gemini-flash-latest"))
        assertTrue(ModelRegistry.GEMINI_LATEST.match("gemini-pro-latest"))
        assertTrue(ModelRegistry.GEMINI_2_5_FLASH.match("gemini-2.5-flash"))
        assertFalse(ModelRegistry.GEMINI_2_5_FLASH.match("gemini-2.5-pro"))
        assertFalse(ModelRegistry.GEMINI_2_5_FLASH.match("gemini-2.5-flash-image-preview"))
        assertTrue(ModelRegistry.GEMINI_2_5_IMAGE.match("gemini-2.5-flash-image"))
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_OUTPUT_MODALITIES.getData("gemini-2.5-flash-image")
        )
        assertEquals(
            listOf(Modality.TEXT),
            ModelRegistry.MODEL_OUTPUT_MODALITIES.getData("gemini-2.5-flash")
        )
    }

    @Test
    fun videoInputDefaults() {
        assertTrue(Modality.VIDEO in ModelRegistry.MODEL_INPUT_MODALITIES.getData("gemini-2.5-flash"))
        assertFalse(Modality.VIDEO in ModelRegistry.MODEL_INPUT_MODALITIES.getData("gemini-2.5-flash-image"))
        assertTrue(Modality.VIDEO in ModelRegistry.MODEL_INPUT_MODALITIES.getData("qwen3-vl-plus"))
        assertFalse(Modality.AUDIO in ModelRegistry.MODEL_INPUT_MODALITIES.getData("qwen3-vl-plus"))
        assertTrue(Modality.AUDIO in ModelRegistry.MODEL_INPUT_MODALITIES.getData("qwen3.8-omni-flash"))
        assertFalse(Modality.VIDEO in ModelRegistry.MODEL_INPUT_MODALITIES.getData("qwen3"))
    }

    @Test
    fun testClaudeSeries() {
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-sonnet-4.5-20250929"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-4.5-sonnet"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-sonnet-4-20250929"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-4-sonnet"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-3.5-sonnet"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-sonnet-5"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-opus-5"))
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("claude-sonnet-5")
        )
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("claude-opus-5")
        )
        assertEquals(1_000_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("claude-sonnet-5"))
        assertEquals(1_000_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("claude-opus-5"))
        assertEquals(200_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("claude-sonnet-4-5-20250929"))
        assertEquals(null, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("claude-sonnet-4.5"))
    }

    @Test
    fun testSpecificityPriority() {
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("kimi-k2.5")
        )
        assertEquals(
            listOf(Modality.TEXT),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("kimi-k2")
        )
    }

    @Test
    fun testOpenAIOModels() {
        assertTrue(ModelRegistry.OPENAI_O_MODELS.match("o1"))
        assertTrue(ModelRegistry.OPENAI_O_MODELS.match("o3-mini"))
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("o3-mini")
        )
    }

    @Test
    fun testGlm5AndMinimaxM25() {
        assertEquals(
            listOf(Modality.TEXT),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("glm-5")
        )
        assertEquals(
            listOf(Modality.TEXT),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("minimax-m2.5")
        )
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("glm-5")
        )
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("minimax-m2.5")
        )
    }

    @Test
    fun testMuseSparkAndGlimmer() {
        val visionInput = listOf(Modality.TEXT, Modality.IMAGE)
        val toolReasoning = listOf(ModelAbility.TOOL, ModelAbility.REASONING)
        assertEquals(visionInput, ModelRegistry.MODEL_INPUT_MODALITIES.getData("muse-spark"))
        assertEquals(visionInput, ModelRegistry.MODEL_INPUT_MODALITIES.getData("muse-spark-1.2"))
        assertEquals(visionInput, ModelRegistry.MODEL_INPUT_MODALITIES.getData("muse-glimmer"))
        assertEquals(visionInput, ModelRegistry.MODEL_INPUT_MODALITIES.getData("muse-glimmer-30b"))
        assertEquals(toolReasoning, ModelRegistry.MODEL_ABILITIES.getData("muse-spark"))
        assertEquals(toolReasoning, ModelRegistry.MODEL_ABILITIES.getData("muse-glimmer-30b"))
    }

    @Test
    fun testDeepseekV4() {
        val reasonerAbilities = ModelRegistry.MODEL_ABILITIES.getData("deepseek-reasoner")
        assertEquals(
            reasonerAbilities,
            ModelRegistry.MODEL_ABILITIES.getData("deepseek-v4-flash")
        )
        assertEquals(
            reasonerAbilities,
            ModelRegistry.MODEL_ABILITIES.getData("deepseek-v4-pro")
        )
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("deepseek-v4-flash-vision-exp")
        )
        assertEquals(
            reasonerAbilities,
            ModelRegistry.MODEL_ABILITIES.getData("deepseek-v4-flash-vision-exp")
        )
        assertEquals(1_000_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-v4-flash"))
        assertEquals(1_000_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-v4-pro"))
        assertEquals(1_000_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-v4-flash-vision-exp"))
        // V3-era models and the legacy API names: 128K.
        assertEquals(128_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-v3"))
        assertEquals(128_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-chat"))
        assertEquals(128_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-reasoner"))
        assertEquals(128_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-r1"))
        assertEquals(128_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-ai/DeepSeek-V3"))
        assertEquals(128_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-v3.1"))
        assertEquals(128_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-v3.2"))
        // deepseek-flash: 1M per the official model table.
        assertEquals(1_000_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("deepseek-flash"))
    }

    @Test
    fun testUnknownIdsAssumeToolSupport() {
        // A manually added OpenAI-compatible model matches no registry entry. Reporting no
        // abilities for it meant the assistant's tools were dropped from every request to it with
        // no hint anywhere — a model that looks fine and quietly cannot use tools. Assume the
        // common case instead, and let the model editor surface the assumption.
        assertEquals(
            listOf(ModelAbility.TOOL),
            ModelRegistry.MODEL_ABILITIES.getData("unknown-model-xyz")
        )
        assertFalse(ModelRegistry.hasEntryFor("unknown-model-xyz"))
        assertTrue(ModelRegistry.hasEntryFor("glm-5"))
    }

    @Test
    fun testKnownModelsKeepTheirOwnAbilities() {
        // The assumption above must not leak into ids the registry does know about: a recognised
        // entry still reports exactly the capabilities it declares.
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("claude-opus-5")
        )
    }

    @Test
    fun testContextLengthDefault() {
        assertEquals(null, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("unknown-model-xyz"))
        assertEquals(128_000, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("gpt-4o"))
        assertEquals(null, ModelRegistry.MODEL_CONTEXT_LENGTH.getData("claude-4-sonnet"))
    }

    @Test
    fun testContextLengthDsl() {
        val model = defineModel {
            tokens("custom", "ctx")
            contextLength(1_000_000)
        }
        assertEquals(1_000_000, model.contextLength)

        val defaultModel = defineModel {
            tokens("custom", "default")
        }
        assertEquals(null, defaultModel.contextLength)
    }
}
