package com.clma.app.data.ai

import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderSetting
import com.clma.app.data.datastore.AutoCompactionThresholdMode
import com.clma.app.data.datastore.ModelCompactionOverride
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.withModelCompactionOverride
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticCompactionPolicyTest {
    @Test
    fun globalPolicyIsUnchangedWithoutOptIn() {
        val model = Model(modelId = "unknown", contextLength = 200_000)
        val policy = Settings(autoCompactionThresholdPercent = 80).automaticCompactionPolicy(model, 10_000)

        assertEquals(160_000, policy.triggerTokens!!)
        assertFalse(policy.fixedTokenFallback)
        assertEquals(40_000, policy.targetTokens)
        assertFalse(policy.modelThreshold)
        assertFalse(policy.modelTarget)
    }

    @Test
    fun overrideBelongsToOneConfiguredProviderEntry() {
        val first = Model(modelId = "gpt-6.2-sol", contextLength = 250_000)
        val second = Model(modelId = first.modelId, contextLength = first.contextLength)
        val firstGateway = ProviderSetting.OpenAI(name = "First gateway", models = listOf(first))
        val secondGateway = ProviderSetting.OpenAI(name = "Second gateway", models = listOf(second))
        val base = Settings(providers = listOf(firstGateway, secondGateway))
        val settings = base.withModelCompactionOverride(firstGateway, first,
            ModelCompactionOverride(thresholdTokensK = 180, targetTokensK = 80))

        val applied = settings.automaticCompactionPolicy(first, 20_000)
        assertEquals(180_000, applied.triggerTokens!!)
        assertEquals(80_000, applied.targetTokens)
        assertTrue(applied.modelThreshold)
        assertTrue(applied.modelTarget)
        assertEquals(base.automaticCompactionPolicy(second, 20_000),
            settings.automaticCompactionPolicy(second, 20_000))
        assertEquals(base.automaticCompactionPolicy(first, 20_000),
            settings.withModelCompactionOverride(firstGateway, first, ModelCompactionOverride())
                .automaticCompactionPolicy(first, 20_000))
    }

    @Test
    fun percentageUsesModelWindowEvenWithFixedGlobalTrigger() {
        val model = Model(modelId = "unknown", contextLength = 200_000)
        val provider = ProviderSetting.OpenAI(models = listOf(model))
        val settings = Settings(
            providers = listOf(provider),
            autoCompactionThresholdMode = AutoCompactionThresholdMode.TOKENS,
            autoCompactionThresholdTokensK = 32,
            contextCompactionTargetTokensK = 12,
        ).withModelCompactionOverride(provider, model, ModelCompactionOverride(thresholdPercent = 70))

        val rule = settings.automaticCompactionPolicy(model, 10_000)
        assertEquals(140_000, rule.triggerTokens!!)
        assertEquals(12_000, rule.targetTokens)
        assertFalse(rule.modelTarget)
    }

    @Test
    fun targetOnlyInheritsTriggerAndPreservesHardLimit() {
        val rule = resolveAutomaticCompactionPolicy(
            override = ModelCompactionOverride(targetTokensK = 24),
            globalMode = AutoCompactionThresholdMode.TOKENS,
            globalPercent = 80,
            globalTokensK = 120,
            window = 100_000,
            inputLimit = 90_000,
            globalTarget = 16_000,
        )
        assertEquals(90_000, rule.triggerTokens!!)
        assertEquals(24_000, rule.targetTokens)
        assertFalse(rule.modelThreshold)
        assertTrue(rule.modelTarget)
    }

    @Test
    fun modelPercentageWithUnknownWindowFallsBackToSavedFixedThreshold() {
        val rule = resolveAutomaticCompactionPolicy(
            override = ModelCompactionOverride(thresholdPercent = 55),
            globalMode = AutoCompactionThresholdMode.TOKENS,
            globalPercent = 80,
            globalTokensK = 32,
            window = null,
            inputLimit = null,
            globalTarget = 16_000,
        )
        assertEquals(32_000, rule.triggerTokens!!)
        assertTrue(rule.fixedTokenFallback)
        assertTrue(rule.modelThreshold)
    }

    @Test
    fun globalPercentageWithUnknownWindowKeepsSavedFixedThresholdAndHardLimit() {
        val rule = resolveAutomaticCompactionPolicy(
            override = null,
            globalMode = AutoCompactionThresholdMode.PERCENT,
            globalPercent = 70,
            globalTokensK = 200,
            window = null,
            inputLimit = 160_000,
            globalTarget = 80_000,
        )
        assertEquals(160_000, rule.triggerTokens!!)
        assertEquals(80_000, rule.targetTokens)
        assertTrue(rule.fixedTokenFallback)
    }

    @Test
    fun onlyRecognizedModelVariantsOfferOptInPresets() {
        assertEquals(120, ModelCompactionOverride.recommendedThresholdTokensK("openai/GPT-6.2-SOL")!!)
        assertEquals(100, ModelCompactionOverride.recommendedThresholdTokensK("x-ai/grok-4.7")!!)
        assertNull(ModelCompactionOverride.recommendedThresholdTokensK("grok-4.7-mini"))
        assertNull(ModelCompactionOverride.recommendedThresholdTokensK("unknown"))
    }
}
