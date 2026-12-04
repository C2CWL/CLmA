package com.clma.app.data.ai

import com.clma.ai.core.MessageRole
import com.clma.ai.provider.ProviderSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.Assert.assertTrue

class SystemPromptBuilderTest {
    private val builder = SystemPromptBuilder()

    private fun requestSections(
        provider: ProviderSetting,
        memory: String = "hot v1",
        cold: String? = "index v1",
        nativeResponsesCacheLayout: Boolean = false,
    ) =
        builder.buildRequestSections(
            provider = provider,
            assistantPrompt = "Fixed instructions",
            memoryPrompt = memory,
            toolPrompts = listOf("Tool docs"),
            systemAddendum = "Trusted surface instructions",
            coldMemoryIndex = cold,
            policyPrompt = "Approval required",
            finalStepInstruction = "Stop using tools",
            nativeResponsesCacheLayout = nativeResponsesCacheLayout,
        )

    @Test
    fun `opted in chat completions keeps the prefix stable when reference data changes`() {
        val provider = ProviderSetting.OpenAI(cacheStableReferenceContext = true, baseUrl = "https://example.test/codex/v1")
        val first = requestSections(provider)
        val second = requestSections(provider, "hot v2", "index v2")
        assertEquals(first.stable, second.stable)
        assertEquals(first.volatile, second.volatile)
        assertTrue(second.stable.contains("Fixed instructions"))
        assertTrue(second.volatile.contains("Trusted surface instructions\n\nStop using tools"))
        assertTrue(second.volatile.endsWith("Approval required"))
        val tail = checkNotNull(second.tail)
        assertEquals(MessageRole.SYSTEM, tail.role)
        assertTrue(tail.isSynthetic)
        assertTrue(tail.toText().endsWith("hot v2\nindex v2"))
        assertFalse(tail.toText().contains("Approval required"))
        assertNull(requestSections(provider, "", null).tail)
    }

    @Test
    fun `native responses marks only memory for turn instructions without moving approval policy`() {
        val provider = ProviderSetting.OpenAI(useResponseApi = true)
        val first = requestSections(provider, nativeResponsesCacheLayout = true)
        val next = requestSections(provider, "hot v2", "index v2", nativeResponsesCacheLayout = true)
        assertEquals(first.stable, next.stable)
        assertEquals(first.volatile, next.volatile)
        assertTrue(next.volatile.contains("Trusted surface instructions"))
        assertTrue(next.volatile.endsWith("Approval required"))
        val tail = checkNotNull(next.tail)
        assertTrue(tail.isResponseTurnReference)
        assertTrue(tail.toText().endsWith("hot v2\nindex v2"))
        assertFalse(tail.toText().contains("Approval required"))
    }

    @Test
    fun `default responses and openrouter retain the legacy system prompt layout`() {
        val providers = listOf(
            ProviderSetting.OpenAI(),
            ProviderSetting.OpenAI(useResponseApi = true, cacheStableReferenceContext = true),
            ProviderSetting.OpenAI(baseUrl = "https://openrouter.ai/api/v1", cacheStableReferenceContext = true),
        )
        val expected = builder.buildSections(
            assistantPrompt = "Fixed instructions",
            memoryPrompt = "hot v1",
            toolPrompts = listOf("Tool docs"),
            systemAddendum = "Trusted surface instructions\n\nindex v1\n\nStop using tools",
            policyPrompt = "Approval required",
        )
        for (provider in providers) {
            val result = requestSections(provider)
            assertEquals(expected, result.stable to result.volatile)
            assertNull(result.tail)
        }
    }

    @Test
    fun `build orders stable sections (assistant, tools) before volatile (memory, addendum)`() {
        val prompt = builder.build(
            assistantPrompt = "Assistant prompt",
            memoryPrompt = "**Memories**\nMemory block",
            toolPrompts = listOf("Tool A", "Tool B"),
            systemAddendum = "Surface addendum",
        )

        assertTrue(prompt.startsWith(SystemPromptBuilder.PRECEDENCE_NOTICE))
        assertTrue(prompt.contains("<user_instructions priority=\"highest\">"))
        assertTrue(prompt.contains("Assistant prompt"))
        assertTrue(prompt.contains("</user_instructions>"))
        assertTrue(prompt.contains("Tool cost guidance: prefer low-cost text tools"))
        assertTrue(prompt.contains(SystemPromptBuilder.REFERENCE_NOTICE))
        assertTrue(prompt.endsWith("Surface addendum"))

        // Stable-first: wrapped assistant + tools precede the volatile memory and addendum.
        assertTrue(prompt.indexOf(SystemPromptBuilder.PRECEDENCE_NOTICE) < prompt.indexOf("<user_instructions"))
        assertTrue(prompt.indexOf("Assistant prompt") < prompt.indexOf("Tool cost guidance"))
        assertTrue(prompt.indexOf("</user_instructions>") < prompt.indexOf("Tool cost guidance"))
        assertTrue(prompt.indexOf("Tool A") < prompt.indexOf("Tool B"))
        assertTrue(prompt.indexOf("Tool B") < prompt.indexOf(SystemPromptBuilder.REFERENCE_NOTICE))
        assertTrue(prompt.indexOf(SystemPromptBuilder.REFERENCE_NOTICE) < prompt.indexOf("**Memories**"))
        assertTrue(prompt.indexOf("**Memories**") < prompt.indexOf("Surface addendum"))
    }

    @Test
    fun `identical shared tool instructions render once in first occurrence order`() {
        val (stable, volatile) = builder.buildSections(
            assistantPrompt = "Assistant instructions",
            toolPrompts = listOf("Shared connector safety", "Other tool docs", "Shared connector safety"),
            policyPrompt = "Runtime approval policy",
        )
        val baseline = builder.buildSections(
            assistantPrompt = "Assistant instructions",
            toolPrompts = listOf("Shared connector safety", "Other tool docs"),
            policyPrompt = "Runtime approval policy",
        )
        assertEquals(baseline, stable to volatile)
        assertTrue(stable.contains("Shared connector safety\nOther tool docs"))
        assertTrue(volatile.endsWith("Runtime approval policy"))
    }

    @Test
    fun `buildSections puts assistant+tools in stable and memory+addendum in volatile`() {
        val (stable, volatile) = builder.buildSections(
            assistantPrompt = "You are helpful.",
            memoryPrompt = "**Memories** m1",
            toolPrompts = listOf("tool_a docs"),
            systemAddendum = "telegram chat_id 5",
        )
        assertTrue(stable.contains("You are helpful."))
        assertTrue(stable.contains("<user_instructions priority=\"highest\">"))
        assertTrue(stable.contains(SystemPromptBuilder.PRECEDENCE_NOTICE))
        assertTrue(stable.contains("tool_a docs"))
        assertTrue(stable.contains("Tool cost guidance"))
        assertFalse(stable.contains("Memories"))
        assertTrue(volatile.contains(SystemPromptBuilder.REFERENCE_NOTICE))
        assertTrue(volatile.contains("**Memories** m1"))
        assertTrue(volatile.contains("telegram chat_id 5"))
        // Tool section is not demoted with an extra notice.
        assertFalse(stable.contains("以下为工具补充说明"))
    }

    @Test
    fun `stable prefix is byte-identical when only volatile inputs change`() {
        fun stableFor(mem: String, addendum: String) = builder.buildSections(
            assistantPrompt = "You are helpful.",
            memoryPrompt = mem,
            toolPrompts = listOf("tool_a docs"),
            systemAddendum = addendum,
        ).first
        // Turn 1 vs turn 2: memory + addendum differ; the cached stable prefix must not.
        assertEquals(stableFor("mem v1", "addendum v1"), stableFor("mem v2 changed", "addendum v2 changed"))
    }

    @Test
    fun `build equals stable joined with volatile`() {
        val (stable, volatile) = builder.buildSections(assistantPrompt = "A", memoryPrompt = "M")
        assertEquals(
            listOf(stable, volatile).filter { it.isNotBlank() }.joinToString("\n"),
            builder.build(assistantPrompt = "A", memoryPrompt = "M"),
        )
    }

    @Test
    fun `blank assistant prompt emits no priority markers`() {
        val (stable, volatile) = builder.buildSections(
            assistantPrompt = "   ",
            memoryPrompt = "**Memories** m1",
            toolPrompts = listOf("tool_a docs"),
        )
        assertFalse(stable.contains("user_instructions"))
        assertFalse(stable.contains(SystemPromptBuilder.PRECEDENCE_NOTICE))
        assertTrue(stable.startsWith("Tool cost guidance"))
        assertTrue(volatile.contains(SystemPromptBuilder.REFERENCE_NOTICE))
        assertTrue(volatile.contains("**Memories** m1"))
    }

    @Test
    fun `empty volatile inputs emit no reference notice`() {
        val (stable, volatile) = builder.buildSections(
            assistantPrompt = "You are helpful.",
            toolPrompts = emptyList(),
        )
        assertTrue(stable.contains("<user_instructions"))
        assertTrue(volatile.isEmpty())
    }
}
