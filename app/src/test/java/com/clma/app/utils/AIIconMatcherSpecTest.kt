package com.clma.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AIIconMatcherSpecTest {
    @Test
    fun earlierRulesWinEvenWhenTheirMatchComesLast() {
        assertEquals("codex.svg", computeAIIconByName("OpenAI CODEX"))
        assertEquals("claude-color.svg", computeAIIconByName("Anthropic Claude"))
        assertEquals("gemini-color.svg", computeAIIconByName("Google Gemini"))
        assertEquals("doubao-color.svg", computeAIIconByName("ByteDance Doubao"))
        assertEquals("doubao-color.svg", computeAIIconByName("火山"))
    }

    @Test
    fun hy4AcceptsSeparatorsAndRequiresBoundaries() {
        for (name in listOf("Hy4", "HY-4Flash", "hy_4.std", "hy 4 standard", "hy.4preview")) {
            assertEquals(name, "hunyuan-color.svg", computeAIIconByName(name))
        }
        for (name in listOf("why4", "hy42", "hy4flashy")) {
            assertNull(name, computeAIIconByName(name))
        }
    }

    @Test
    fun regexBoundariesDistinguishOverlappingNames() {
        assertEquals("ollama.svg", computeAIIconByName("Ollama"))
        assertEquals("meta-color.svg", computeAIIconByName("Llama-3"))
        assertEquals("metaso.svg", computeAIIconByName("metaso"))
        assertEquals("openai.svg", computeAIIconByName("o3-mini"))
    }

    @Test
    fun modelAndDisplayUseLastSegmentButProviderUsesWholeName() {
        assertEquals("qwen-color.svg", computeModelIconPath(" codex/ qwen /// ", "GPT", "Google"))
        assertEquals("claude-color.svg", computeModelIconPath("gpt/local", " codex/Claude// ", "GPT"))
        assertEquals("google-color.svg", computeModelIconPath("local", "gpt/local", "Google/local"))
        assertNull(computeModelIconPath("", "", "  "))
        assertNull(computeModelIconPath("local", "unknown", null))
    }
}
