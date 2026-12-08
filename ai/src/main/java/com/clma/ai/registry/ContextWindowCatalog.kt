package com.clma.ai.registry

/** Nominal catalog windows, not promises made by a gateway. Never alters wire model IDs. */
object ContextWindowCatalog {
    private val idPath = Regex("[a-z0-9_][a-z0-9._+@-]*(/[a-z0-9_][a-z0-9._+@-]*)*")
    private val aliases = mapOf("hy4flash" to "hy4-flash")
    // The WorkBuddy free route uses upstream Hy4 Flash; actual account limits may differ.
    private val routedAliases = mapOf("workbuddy/hy4flash-free" to "hy4-flash")

    // Native Codex uses product defaults rather than the API nominal context window.
    // https://learn.chatgpt.com/docs/models
    private val codexDefaults = mapOf("gpt-6.2-sol" to 500_000, "gpt-6.2-astra" to 272_000)

    fun lookup(modelId: String, nativeCodex: Boolean = false): Int? {
        val normalized = modelId.trim().lowercase()
        if (!idPath.matches(normalized)) return null
        val leaf = normalized.substringAfterLast('/')
        val canonical = routedAliases[normalized] ?: aliases[leaf] ?: leaf
        return if (nativeCodex) codexDefaults[canonical] else upstreamModelContextWindows[canonical]
    }
}
