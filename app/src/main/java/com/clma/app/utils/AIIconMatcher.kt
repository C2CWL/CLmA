package com.clma.app.utils

import java.util.concurrent.ConcurrentHashMap

private val iconCache = ConcurrentHashMap<String, String>()

// Priority follows declaration order, regardless of match position.
private val iconRules = listOf(
    Regex("codex") to "codex.svg",
    Regex("""(gpt|openai|o\d)""") to "openai.svg",
    Regex("(gemini|nano-banana)") to "gemini-color.svg",
    Regex("google") to "google-color.svg",
    Regex("claude") to "claude-color.svg",
    Regex("anthropic") to "anthropic.svg",
    Regex("deepseek") to "deepseek-color.svg",
    Regex("grok") to "xai.svg",
    Regex("qwen|qwq|qvq") to "qwen-color.svg",
    Regex("doubao|豆包|火山") to "doubao-color.svg",
    Regex("openrouter") to "openrouter.svg",
    Regex("zhipu|智谱|glm") to "zhipu-color.svg",
    Regex("mistral") to "mistral-color.svg",
    Regex("""meta\b|(?<!o)llama|muse""") to "meta-color.svg",
    Regex("""hunyuan|tencent|混元|(?<![a-z0-9])hy[-_.\s]?4(?:[-_.\s]?(?:flash|std|standard|preview))?(?![a-z0-9])""") to "hunyuan-color.svg",
    Regex("gemma") to "gemma-color.svg",
    Regex("perplexity") to "perplexity-color.svg",
    Regex("aliyun|阿里云|百炼") to "alibabacloud-color.svg",
    Regex("bytedance|火山") to "bytedance-color.svg",
    Regex("silicon|硅基") to "siliconflow.svg",
    Regex("ollama") to "ollama.svg",
    Regex("github") to "github.svg",
    Regex("cloudflare") to "cloudflare-color.svg",
    Regex("minimax") to "minimax-color.svg",
    Regex("xai") to "xai.svg",
    Regex("juhenext") to "juhenext.png",
    Regex("kimi|k3") to "kimi-color.svg",
    Regex("moonshot|月之暗面") to "moonshot.svg",
    Regex("step|阶跃") to "stepfun-color.svg",
    Regex("intern|书生") to "internlm-color.svg",
    Regex("cohere|command-.+") to "cohere-color.svg",
    Regex("tavern") to "tavern.png",
    Regex("cerebras") to "cerebras-color.svg",
    Regex("nvidia") to "nvidia-color.svg",
    Regex("ppio|派欧") to "ppio-color.svg",
    Regex("vercel") to "vercel.svg",
    Regex("groq") to "groq.svg",
    Regex("ling|ring|百灵") to "ling.png",
    Regex("mimo|xiaomi|小米") to "xiaomimimo.svg",
    Regex("longcat") to "longcat-color.svg",
    Regex("elevenlabs") to "elevenlabs.svg",
    Regex("fish.?audio|fishaudio") to "fish-audio.svg",
    Regex("linkup") to "linkup.png",
    Regex("bing") to "bing.png",
    Regex("tavily") to "tavily.png",
    Regex("exa") to "exa.png",
    Regex("brave") to "brave.svg",
    Regex("metaso|秘塔") to "metaso.svg",
    Regex("firecrawl") to "firecrawl.svg",
    Regex("jina") to "jina.svg",
    Regex("searxng") to "searxng.svg",
)

fun computeAIIconByName(name: String): String? {
    iconCache[name]?.let { return it }
    val lower = name.lowercase()
    val icon = iconRules.firstOrNull { it.first.containsMatchIn(lower) }?.second ?: return null
    iconCache[name] = icon
    return icon
}

private fun String.modelLeaf() = trim().trimEnd('/').substringAfterLast('/').trim()

internal fun computeModelIconPath(modelId: String, displayName: String, providerName: String?): String? =
    computeAIIconByName(modelId.modelLeaf())
        ?: computeAIIconByName(displayName.modelLeaf())
        ?: providerName?.takeIf { it.isNotBlank() }?.let(::computeAIIconByName)
