package com.clma.app.data.ai

import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderSetting
import com.clma.app.data.datastore.AutoCompactionThresholdMode
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.getEffectiveContextLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Wire-level coverage for the window resolution callers actually use
 * ([Settings.getEffectiveContextLength]).
 *
 * The reported bug: DeepSeek publishes no `context_length`, so `Model.contextLength` is null and
 * the reminder transformer's window lookup came back empty — on model ids whose window the static
 * registry has known all along. The reminder then never fired, while automatic compaction (which
 * had a fallback) still did.
 */
class ContextWindowWiringTest {

    @Test
    fun `a provider that publishes no window still resolves through the registry`() {
        val settings = Settings(autoCompactionThresholdMode = AutoCompactionThresholdMode.PERCENT)
        val model = Model(modelId = "deepseek-v4-pro", contextLength = null)

        assertEquals(1_000_000, settings.getEffectiveContextLength(model))
    }

    @Test
    fun `an explicit token ceiling still wins over the registry`() {
        val settings = Settings(
            autoCompactionThresholdMode = AutoCompactionThresholdMode.TOKENS,
            autoCompactionThresholdTokensK = 372,
        )
        val model = Model(modelId = "deepseek-v4-pro", contextLength = null)

        assertEquals(372_000, settings.getEffectiveContextLength(model))
    }

    @Test
    fun `an advertised window is kept as is`() {
        val settings = Settings(autoCompactionThresholdMode = AutoCompactionThresholdMode.PERCENT)
        val model = Model(modelId = "some-gateway-model-x", contextLength = 200_000)

        assertEquals(200_000, settings.getEffectiveContextLength(model))
    }

    @Test
    fun `percent threshold gains a window for namespaced Sol without an explicit supplier`() {
        val settings = Settings(autoCompactionThresholdMode = AutoCompactionThresholdMode.PERCENT)
        val model = Model(modelId = "relay/openai/GPT-6.2-SOL")
        val window = settings.getEffectiveContextLength(model)!!
        assertEquals(1_050_000, window)
        assertEquals(840_000L, window.toLong() * 80L / 100L)
        assertEquals(500_000, settings.getEffectiveContextLength(model.copy(advertisedContextLength = 500_000)))
        assertEquals(32_000, settings.getEffectiveContextLength(model.copy(
            contextLength = 32_000, advertisedContextLength = 500_000,
        )))
    }

    @Test
    fun `actual native Codex adapter selects the separate product window`() {
        val sol = Model(modelId = "gpt-6.2-sol")
        val settings = Settings(
            providers = listOf(ProviderSetting.Codex(models = listOf(sol))),
            autoCompactionThresholdMode = AutoCompactionThresholdMode.PERCENT,
        )
        assertEquals(500_000, settings.getEffectiveContextLength(sol))
        assertEquals(380_000, settings.getEffectiveContextLength(sol.copy(advertisedContextLength = 380_000)))
        assertEquals(1_050_000, settings.getEffectiveContextLength(sol.copy(
            providerOverwrite = ProviderSetting.OpenAI(),
            advertisedContextLength = 380_000,
        )))
    }

    /** A window nobody knows stays unknown: percent-based features must switch off, not guess. */
    @Test
    fun `an unknown model without metadata resolves to no window`() {
        val settings = Settings(autoCompactionThresholdMode = AutoCompactionThresholdMode.PERCENT)

        assertNull(settings.getEffectiveContextLength(Model(modelId = "some-gateway-model-x")))
        assertNull(settings.getEffectiveContextLength(null))
    }
}
