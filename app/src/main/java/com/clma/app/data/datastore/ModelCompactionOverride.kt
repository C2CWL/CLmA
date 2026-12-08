package com.clma.app.data.datastore

import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderSetting
import kotlinx.serialization.Serializable

/** Scoped to the configured provider and model entry, never the API model name. */
@Serializable
data class ModelCompactionOverride(
    val thresholdPercent: Int? = null,
    val thresholdTokensK: Int? = null,
    val targetTokensK: Int? = null,
) {
    internal val isEmpty get() = thresholdPercent == null && thresholdTokensK == null && targetTokensK == null

    companion object {
        const val MIN_PERCENT = 5
        const val MAX_PERCENT = 95
        const val MAX_TOKENS_K = Int.MAX_VALUE / 1_000

        fun recommendedThresholdTokensK(modelId: String): Int? {
            val id = modelId.substringAfterLast('/').trim().lowercase()
            return when {
                id == "gpt-6.2-sol" || GPT_SOL_DATE.matches(id) -> 120
                id == "grok-4.7" || GROK_DATE.matches(id) -> 100
                else -> null
            }
        }

        private val GPT_SOL_DATE = Regex("""gpt-6\.2-sol-\d{4}-\d{2}-\d{2}""")
        private val GROK_DATE = Regex("""grok-4\.7-\d{4}-\d{2}-\d{2}""")
    }
}

internal fun modelCompactionKey(provider: ProviderSetting, model: Model): String =
    "${provider.id}/${model.id}"

internal fun Settings.withModelCompactionOverride(
    provider: ProviderSetting,
    model: Model,
    override: ModelCompactionOverride,
): Settings {
    // Don't write an orphan rule if the entry was deleted while the editor was open.
    if (providers.none { it.id == provider.id && it.models.any { item -> item.id == model.id } }) return this
    val key = modelCompactionKey(provider, model)
    return copy(modelCompactionOverrides = if (override.isEmpty) {
        modelCompactionOverrides - key
    } else {
        modelCompactionOverrides + (key to override)
    })
}
