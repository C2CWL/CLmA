package com.clma.app.ui.pages.setting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderModelGroupsTest {
    @Test
    fun `relay namespaces do not replace the model's own brand`() {
        assertEquals(ProviderModelBrand.DEEPSEEK, brand("workbuddy/deepseek-v4.1-flash"))
        assertEquals(ProviderModelBrand.DEEPSEEK, brand("deepseek_web/deepseek-chat"))
        assertEquals(ProviderModelBrand.HUNYUAN, brand("workbuddy/hy4flash-free"))
        assertEquals(ProviderModelBrand.GEMMA, brand("google/gemma-4-e2b"))
    }

    @Test
    fun `recognized namespaces and display names cover opaque IDs`() {
        assertEquals(ProviderModelBrand.CLAUDE, brand("anthropic/opaque-id"))
        assertEquals(ProviderModelBrand.CLAUDE, brand("us.anthropic.claude-sonnet-4-v1:0"))
        assertEquals(ProviderModelBrand.QWEN, ProviderModelBrand.infer("endpoint-abc", "Qwen3.5 Instruct"))
    }

    @Test
    fun `well known model lines have their own brand`() {
        val cases = mapOf(
            "glm-5" to ProviderModelBrand.GLM,
            "kimi-k2.5" to ProviderModelBrand.KIMI,
            "mimo-v2-flash" to ProviderModelBrand.MIMO,
            "MiniMax-M2.7" to ProviderModelBrand.MINIMAX,
            "step-3.5-flash" to ProviderModelBrand.STEPFUN,
            "Qwen/Qwen3.5-0.8B" to ProviderModelBrand.QWEN,
            "codex-mini-latest" to ProviderModelBrand.OPENAI,
            "o4-mini" to ProviderModelBrand.OPENAI,
            "gemini-2.5-flash" to ProviderModelBrand.GEMINI,
            "openrouter/x-ai/grok-4" to ProviderModelBrand.GROK,
            "bytedance/seedream-4.0" to ProviderModelBrand.DOUBAO,
        )
        cases.forEach { (id, expected) -> assertEquals(id, expected, brand(id)) }
    }

    @Test
    fun `unrecognized relays and ambiguous prefixes go to other models`() {
        assertEquals(ProviderModelBrand.OTHER, brand("openrouter/auto"))
        assertEquals(ProviderModelBrand.OTHER, brand("workbuddy/unknown-model"))
        assertEquals(ProviderModelBrand.OTHER, brand("gptproxy/fallback"))
        assertEquals(ProviderModelBrand.OTHER, brand("stepwise-v1"))
    }

    @Test
    fun `search combines vendor and model terms without exposing an entire unrelated group`() {
        val terms = providerModelSearchTerms("  OpenAI\tMINI  ")
        assertTrue(providerModelMatches(terms, "OpenAI", "o4-mini", "o4-mini"))
        assertFalse(providerModelMatches(terms, "OpenAI", "o3-pro", "o3-pro"))
        assertTrue(providerModelMatches(listOf("其他"), "其他模型", "opaque", "Opaque"))
        assertTrue(providerModelMatches(providerModelSearchTerms(" "), "OpenAI", "o3-pro", "o3-pro"))
    }

    private fun brand(id: String) = ProviderModelBrand.infer(id, id)
}
