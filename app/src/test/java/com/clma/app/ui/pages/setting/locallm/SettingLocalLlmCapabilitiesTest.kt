package com.clma.app.ui.pages.setting.locallm

import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.ProviderSetting
import com.clma.locallm.LocalRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins llama.cpp capability derivation: new pinned text presets do not assume tool
 * compatibility; only vision catalog entries accept IMAGE and sparse VIDEO previews.
 */
class SettingLocalLlmCapabilitiesTest {

    @Test
    fun `new GGUF presets do not enable unverified tool calls or vision`() {
        val newPicks = com.clma.llamacpp.LlamaCppCatalog.ENTRIES.filter { it.pin != null }
        assertEquals(5, newPicks.size)
        newPicks.forEach { entry ->
            val caps = deriveLocalModelCapabilities(entry.file)
            assertEquals(listOf(Modality.TEXT), caps.inputModalities)
            assertFalse(ModelAbility.TOOL in caps.abilities)
        }
    }

    @Test
    fun `visual weights and projectors never register as chat models`() {
        val provider = ProviderSetting.LlamaCppLocal()
        listOf("Qwen3VL-2B-Instruct-Q8_0.gguf", "mmproj-Qwen3VL-2B-Instruct-F16.gguf").forEach { name ->
            val result = registerInstalledModel(provider, Model(modelId = name))
            assertTrue(result.models.isEmpty())
        }
    }

    @Test
    fun `vision catalog entry advertises image and video preview`() {
        val caps = deriveLocalModelCapabilities("Qwen3VL-2B-Instruct-Q8_0.gguf")
        assertEquals(listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO), caps.inputModalities)
    }

    @Test
    fun `llama cpp catalog file gets TOOL and REASONING from its tags`() {
        val caps = deriveLocalModelCapabilities("Qwen3-4B-Q4_K_M.gguf")

        assertEquals(listOf(Modality.TEXT), caps.inputModalities)
        assertEquals(listOf(ModelAbility.TOOL, ModelAbility.REASONING), caps.abilities)
    }

    @Test
    fun `llama cpp file outside the catalog still gets TOOL, never REASONING`() {
        val caps = deriveLocalModelCapabilities("some-manual-model.gguf")

        assertEquals(listOf(Modality.TEXT), caps.inputModalities)
        assertEquals(listOf(ModelAbility.TOOL), caps.abilities)
    }

    @Test
    fun `text-only llama cpp does not derive IMAGE input`() {
        val caps = deriveLocalModelCapabilities("Qwen3-0.6B-Q8_0.gguf")

        assertFalse(Modality.IMAGE in caps.inputModalities)
    }

    @Test
    fun `enableAfterFirstDownload enables a llama cpp provider`() {
        val enabled = enableAfterFirstDownload(ProviderSetting.LlamaCppLocal(enabled = false))

        assertTrue((enabled as ProviderSetting.LlamaCppLocal).enabled)
    }

    @Test
    fun `enableAfterFirstDownload leaves an unrelated provider untouched`() {
        val original = ProviderSetting.OpenAI(enabled = false)

        assertEquals(original, enableAfterFirstDownload(original))
    }

    @Test
    fun `registerInstalledModel appends when no existing model shares the modelId`() {
        val provider = ProviderSetting.LlamaCppLocal()
        val model = Model(modelId = "Qwen3-0.6B-Q8_0.gguf", displayName = "Qwen3-0.6B-Q8_0.gguf")

        val result = registerInstalledModel(provider, model) as ProviderSetting.LlamaCppLocal

        assertEquals(listOf(model), result.models)
    }

    @Test
    fun `registerInstalledModel updates the existing entry instead of appending a duplicate`() {
        val original = Model(modelId = "Qwen3-0.6B-Q8_0.gguf", displayName = "old name")
        val provider = ProviderSetting.LlamaCppLocal(models = listOf(original))
        // Re-installing the same file (e.g. a re-download) derives a fresh Model with a new
        // random id, matching what collectInstallProgress builds on every Done event.
        val reinstalled = Model(modelId = "Qwen3-0.6B-Q8_0.gguf", displayName = "Qwen3-0.6B-Q8_0.gguf")

        val result = registerInstalledModel(provider, reinstalled) as ProviderSetting.LlamaCppLocal

        // Exactly one entry survives, carrying the ORIGINAL model's id (so a subsequent
        // id-keyed delete still finds it) but the freshly derived fields.
        assertEquals(1, result.models.size)
        assertEquals(original.id, result.models.single().id)
        assertEquals("Qwen3-0.6B-Q8_0.gguf", result.models.single().displayName)
    }

    @Test
    fun `registerInstalledModel leaves other installed models on the provider untouched`() {
        val other = Model(modelId = "other.gguf", displayName = "other.gguf")
        val target = Model(modelId = "target.gguf", displayName = "old")
        val provider = ProviderSetting.LlamaCppLocal(models = listOf(other, target))
        val reinstalled = Model(modelId = "target.gguf", displayName = "target.gguf")

        val result = registerInstalledModel(provider, reinstalled) as ProviderSetting.LlamaCppLocal

        assertEquals(2, result.models.size)
        assertTrue(result.models.any { it.id == other.id && it.displayName == "other.gguf" })
    }
}
