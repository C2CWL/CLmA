package com.clma.app.data.datastore

import com.clma.ai.provider.ProviderSetting
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.uuid.Uuid

class ProviderGroupsTest {
    @Test
    fun `official gateways aggregators subscriptions and local providers are distinct`() {
        fun group(name: String) = DEFAULT_PROVIDERS.first { it.name == name }.category()
        assertEquals(ProviderCategory.INTERNATIONAL_OFFICIAL, group("OpenAI"))
        assertEquals(ProviderCategory.INTERNATIONAL_OFFICIAL, group("xAI"))
        assertEquals(ProviderCategory.INTERNATIONAL_OFFICIAL, group("Mistral"))
        assertEquals(ProviderCategory.INTERNATIONAL_THIRD_PARTY, group("OpenRouter"))
        assertEquals(ProviderCategory.INTERNATIONAL_THIRD_PARTY, group("Vercel AI Gateway"))
        assertEquals(ProviderCategory.DOMESTIC_OFFICIAL, group("DeepSeek"))
        assertEquals(ProviderCategory.DOMESTIC_THIRD_PARTY, group("硅基流动"))
        assertEquals(ProviderCategory.SUBSCRIPTION, group("Codex"))
        assertEquals(ProviderCategory.SUBSCRIPTION, group("Grok"))
        assertEquals(ProviderCategory.SUBSCRIPTION, group("Gemini OAuth"))
        assertEquals(ProviderCategory.LOCAL, ProviderSetting.LlamaCppLocal().category())
        val custom = DEFAULT_PROVIDERS.first { it.name == "OpenAI" }.copyProvider(Uuid.random())
        assertEquals(ProviderCategory.OTHER, custom.category())
    }

    @Test
    fun `enabled local and API providers appear only in the enabled view until disabled`() {
        val openAI = (DEFAULT_PROVIDERS.first { it.name == "OpenAI" } as ProviderSetting.OpenAI)
            .copy(enabled = true, apiKey = "[CLMA_CREDENTIAL]")
        val local = ProviderSetting.LlamaCppLocal(enabled = true)
        val providers = listOf(openAI, local)
        assertEquals(providers, visibleProviders(providers, null, ""))
        assertEquals(emptyList<ProviderSetting>(), visibleProviders(providers, ProviderCategory.LOCAL, ""))
        assertEquals(emptyList<ProviderSetting>(), visibleProviders(providers, openAI.category(), ""))
        val disabled = openAI.copy(enabled = false)
        val changed = listOf(disabled, local)
        assertEquals(listOf(local), visibleProviders(changed, null, ""))
        assertEquals(listOf(disabled), visibleProviders(changed, disabled.category(), ""))
        assertEquals(listOf(disabled), visibleProviders(changed, null, "openai"))
    }

    @Test
    fun `moving within a category preserves hidden slots and rejects cross section drags`() {
        val a = ProviderSetting.OpenAI(name = "A", enabled = true)
        val b = ProviderSetting.OpenAI(name = "B", enabled = false)
        val c = ProviderSetting.OpenAI(name = "C", enabled = true)
        val providers = listOf(a, b, c)
        assertEquals(listOf(c, b, a), moveProviderWithinSection(providers, null, c.id.toString(), a.id.toString()))
        assertEquals(providers, moveProviderWithinSection(providers, null, c.id.toString(), b.id.toString()))
    }
}
