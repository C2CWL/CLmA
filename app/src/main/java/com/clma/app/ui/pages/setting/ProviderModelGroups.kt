package com.clma.app.ui.pages.setting

/** Display-only grouping; never infer capabilities or change the upstream model ID here. */
internal enum class ProviderModelBrand(
    val label: String,
    modelPrefix: String,
    vararg namespaces: String,
) {
    OPENAI("OpenAI", "(?:chat)?gpt|o[1-9]|codex|dall-e|sora|whisper|text-embedding", "openai"),
    CLAUDE("Claude", "claude", "anthropic", "claude"),
    GEMINI("Gemini", "gemini|imagen|veo|nano-banana|textembedding-gecko", "google", "gemini"),
    GEMMA("Gemma", "(?:code|pali|shield|recurrent)?gemma"),
    DEEPSEEK("DeepSeek", "deepseek", "deepseek", "deepseek-ai", "deepseek_web"),
    GLM("GLM", "(?:chat)?glm|cogview|zhipu|智谱", "zai", "z-ai", "thudm", "zhipu", "bigmodel"),
    HUNYUAN("Hunyuan", "hunyuan|混元|hy[34](?:flash|turbo|vision|image|video)?", "tencent", "hunyuan", "tencent-hunyuan"),
    KIMI("Kimi", "kimi|moonshot|月之暗面", "moonshot", "moonshotai", "kimi"),
    MIMO("MiMo", "mimo|xiaomi|小米", "xiaomi", "xiaomimimo"),
    MINIMAX("MiniMax", "minimax|hailuo|abab", "minimax", "minimaxai"),
    STEPFUN("StepFun", "stepfun|step[-_]?[0-9]+|阶跃", "stepfun", "stepfun-ai", "stepfun-ai-team"),
    QWEN("Qwen", "(?:code)?qwen[0-9]*|qwq|qvq|通义千问", "qwen", "qwenlm", "alibaba", "dashscope"),
    DOUBAO("Doubao", "doubao|豆包|seed(?:ream|ance|asr|tts)?[0-9]*", "bytedance", "volcengine", "doubao"),
    GROK("Grok", "grok", "x-ai", "xai"),
    MISTRAL("Mistral", "mistral|mixtral|magistral|ministral|devstral|codestral|pixtral|voxtral", "mistralai", "mistral"),
    LLAMA("Llama", "(?:code|tiny)?llama[0-9]*", "meta", "meta-llama"),
    COHERE("Cohere", "cohere|command-r|command-a", "cohere"),
    PERPLEXITY("Perplexity", "sonar|perplexity", "perplexity"),
    INTERNLM("InternLM", "internlm[0-9]*|intern-s[0-9]+", "internlm"),
    LONGCAT("LongCat", "longcat", "meituan", "meituan-longcat"),
    NEMOTRON("NVIDIA", "nemotron[0-9]*", "nvidia"),
    BAIDU("ERNIE", "ernie[0-9]*|文心", "baidu"),
    PANGU("Pangu", "(?:open)?pangu[0-9]*|盘古", "huawei"),
    OTHER("", "");

    private val prefix = Regex("^(?:$modelPrefix)(?=[^a-z0-9]|$)", RegexOption.IGNORE_CASE)
    private val knownNamespaces = namespaces.toSet()
    private fun matchesModel(name: String) = this != OTHER && prefix.containsMatchIn(name)
    private fun matchesNamespace(token: String) = token in knownNamespaces

    companion object {
        private val bedrockVendors = setOf("anthropic", "meta", "mistral", "cohere", "deepseek", "openai")
        private val regionPrefix = Regex("^(?:us|eu|apac|global)\\.")

        fun infer(modelId: String, displayName: String): ProviderModelBrand {
            val segments = modelId.trim().lowercase().split('/')
            val name = displayName.trim().lowercase().substringAfterLast('/')
            // The model itself outranks the relay/organization: e.g. workbuddy/deepseek-v4.
            // Keep dots in ordinary versions; only strip a recognized regional namespace.
            val regional = regionPrefix.replace(segments.last(), "")
            val qualified = regional.substringAfter('.', regional)
            fun match(candidate: String) = entries.firstOrNull { it.matchesModel(candidate) }
            return match(segments.last())
                ?: match(regional)
                ?: qualified.takeIf { it != regional && regional.substringBefore('.') in bedrockVendors }
                    ?.let(::match)
                ?: match(name)
                ?: segments.dropLast(1).asReversed().firstNotNullOfOrNull { namespace ->
                    entries.firstOrNull { it.matchesNamespace(namespace) }
                }
                ?: OTHER
        }
    }
}

private val modelSearchWhitespace = Regex("\\s+")

internal fun providerModelSearchTerms(query: String): List<String> =
    query.split(modelSearchWhitespace).filter(String::isNotBlank)

internal fun providerModelMatches(terms: List<String>, brand: String, id: String, displayName: String): Boolean =
    terms.all { brand.contains(it, ignoreCase = true) || id.contains(it, ignoreCase = true) ||
        displayName.contains(it, ignoreCase = true) }
