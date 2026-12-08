package com.clma.ai.registry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContextWindowCatalogTest {
    @Test fun `verified model ids survive gateway prefixes and case`() {
        assertEquals(1_050_000, ContextWindowCatalog.lookup("any-gateway/openai/GPT-6.2-SOL"))
        assertEquals(500_000, ContextWindowCatalog.lookup("grok-4.7"))
        assertEquals(1_000_000, ContextWindowCatalog.lookup("workbuddy/deepseek-v4-pro"))
        assertEquals(1_000_000, ContextWindowCatalog.lookup("workbuddy/deepseek-v4.1-flash"))
        assertEquals(1_048_576, ContextWindowCatalog.lookup("workbuddy/kimi-k3.1-pro"))
        assertEquals(1_048_576, ContextWindowCatalog.lookup("workbuddy/hy4flash-free"))
        assertEquals(1_000_000, ContextWindowCatalog.lookup("zcode/glm-5.3-flash"))
        assertEquals(1_000_000, ContextWindowCatalog.lookup("minimax-code/MiniMax-M3.1-Flash"))
    }

    @Test fun `unverified aliases and suffixes remain unknown`() {
        listOf("workbuddy/hy4std", "gpt-6.2-sol-99999999", "deepseek-v4.9-flash",
            "relay/gpt-6.2-sol?x=1", "MiniMax-M3.1-Flash minimax-code/").forEach {
            assertNull(it, ContextWindowCatalog.lookup(it))
        }
    }

    @Test fun `native Codex never falls back to the API nominal limits`() {
        assertEquals(500_000, ContextWindowCatalog.lookup("gpt-6.2-sol", nativeCodex = true))
        assertEquals(272_000, ContextWindowCatalog.lookup("gpt-6.2-astra", nativeCodex = true))
        assertNull(ContextWindowCatalog.lookup("gpt-4o", nativeCodex = true))
    }
}
