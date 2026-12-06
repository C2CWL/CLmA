package com.clma.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelIconMatcherTest {
    @Test
    fun hy4AliasesUseHunyuanInsteadOfTheGatewayPrefix() {
        listOf("Hy4FLASH", "workbuddy/hy4flash-free", "workbuddy/hy4std", "Tencent/Hy4-flash-FP8", "hy4 preview").forEach { id ->
            assertEquals(id, "hunyuan-color.svg", computeModelIconPath(id, id, "OpenRouter"))
        }
    }

    @Test
    fun knownFamilyWinsOverTheNamedProviderAndRoute() {
        assertEquals("claude-color.svg", computeModelIconPath("openai/claude-sonnet", "My model", "OpenAI"))
        assertEquals("qwen-color.svg", computeModelIconPath("alias-77", "Qwen Turbo", "OpenRouter"))
    }

    @Test
    fun unknownModelsFallbackToTheProviderButNotTheNamespace() {
        assertEquals("openrouter.svg", computeModelIconPath("alias-77", "Custom", "OpenRouter"))
        assertNull(computeModelIconPath("openai/alias-77", "Custom", "All in"))
        assertNull(computeModelIconPath("workbuddy/myhy4flash", "Custom", "All in"))
    }
}
