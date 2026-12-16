package com.clma.search

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

/** Pins the stored format of search settings and the provider registry. */
class SearchServiceOptionsFormatSpecTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val id = "0f8f3b5e-7c1a-4d2b-9e3f-112233445566"

    private fun decode(text: String) = json.decodeFromString(SearchServiceOptions.serializer(), text)

    @Test
    fun discriminatorsAreStable() {
        val expected = mapOf(
            SearchServiceOptions.BingLocalOptions::class to "bing_local",
            SearchServiceOptions.DuckDuckGoOptions::class to "duckduckgo",
            SearchServiceOptions.ZhipuOptions::class to "zhipu",
            SearchServiceOptions.DoubaoOptions::class to "doubao",
            SearchServiceOptions.TavilyOptions::class to "tavily",
            SearchServiceOptions.ExaOptions::class to "exa",
            SearchServiceOptions.SearXNGOptions::class to "searxng",
            SearchServiceOptions.LinkUpOptions::class to "linkup",
            SearchServiceOptions.BraveOptions::class to "brave",
            SearchServiceOptions.MetasoOptions::class to "metaso",
            SearchServiceOptions.OllamaOptions::class to "ollama",
            SearchServiceOptions.PerplexityOptions::class to "perplexity",
            SearchServiceOptions.FirecrawlOptions::class to "firecrawl",
            SearchServiceOptions.JinaOptions::class to "jina",
            SearchServiceOptions.BochaOptions::class to "bocha",
            SearchServiceOptions.GrokOptions::class to "grok",
            SearchServiceOptions.TinyfishOptions::class to "tinyfish",
            SearchServiceOptions.SerperOptions::class to "serper",
            SearchServiceOptions.CustomJsOptions::class to "custom_js",
        )
        assertEquals(expected.keys.toList(), SearchServiceOptions.TYPES.keys.toList())
        expected.forEach { (type, serialName) ->
            val instance = SearchServiceOptions.create(type)
            val encoded = json.encodeToJsonElement(SearchServiceOptions.serializer(), instance).jsonObject
            assertEquals(serialName, encoded["type"]!!.jsonPrimitive.content)
            assertEquals(instance, decode(encoded.toString()).let { if (it is SearchServiceOptions.BingLocalOptions) instance else it })
            assertEquals(type, decode("""{"type":"$serialName","id":"$id"}""")::class)
        }
    }

    @Test
    fun missingFieldsFallBackToDefaults() {
        val tavily = decode("""{"type":"tavily","id":"$id"}""") as SearchServiceOptions.TavilyOptions
        assertEquals(Uuid.parse(id), tavily.id)
        assertEquals("", tavily.apiKey)
        assertEquals("advanced", tavily.depth)
        val doubao = decode("""{"type":"doubao","id":"$id"}""") as SearchServiceOptions.DoubaoOptions
        assertEquals(DoubaoSearchMode.CUSTOM, doubao.mode)
        val linkup = decode("""{"type":"linkup","id":"$id"}""") as SearchServiceOptions.LinkUpOptions
        assertEquals("standard", linkup.depth)
        val jina = decode("""{"type":"jina","id":"$id"}""") as SearchServiceOptions.JinaOptions
        assertEquals("https://s.jina.ai/", jina.searchUrl)
        assertEquals("https://r.jina.ai/", jina.scrapeUrl)
        val bocha = decode("""{"type":"bocha","id":"$id"}""") as SearchServiceOptions.BochaOptions
        assertTrue(bocha.summary)
        val grok = decode("""{"type":"grok","id":"$id"}""") as SearchServiceOptions.GrokOptions
        assertEquals("grok-4-1-fast-non-reasoning", grok.model)
        assertEquals("https://api.x.ai/v1/responses", grok.customUrl)
        assertTrue(grok.systemPrompt.startsWith("You are a helpful search assistant."))
        val perplexity = decode("""{"type":"perplexity","id":"$id"}""") as SearchServiceOptions.PerplexityOptions
        assertEquals(null, perplexity.maxTokens)
        val custom = decode("""{"type":"custom_js","id":"$id"}""") as SearchServiceOptions.CustomJsOptions
        assertEquals(SearchServiceOptions.CustomJsOptions.DEFAULT_SEARCH_SCRIPT, custom.searchScript)
        assertEquals("", custom.scrapeScript)
        assertEquals("Custom JS", custom.displayName)
    }

    @Test
    fun storedFieldsAreRead() {
        val doubao = decode("""{"type":"doubao","id":"$id","apiKey":"k","mode":"global"}""") as SearchServiceOptions.DoubaoOptions
        assertEquals("k", doubao.apiKey)
        assertEquals(DoubaoSearchMode.GLOBAL, doubao.mode)
        val perplexity = decode("""{"type":"perplexity","id":"$id","maxTokens":5,"maxTokensPerPage":6}""") as SearchServiceOptions.PerplexityOptions
        assertEquals(5, perplexity.maxTokens)
        assertEquals(6, perplexity.maxTokensPerPage)
        val custom = decode("""{"type":"custom_js","id":"$id","name":"Mine","searchScript":"s","scrapeScript":"t"}""") as SearchServiceOptions.CustomJsOptions
        assertEquals("Mine", custom.displayName)
        assertEquals("t", custom.scrapeScript)
    }

    @Test
    fun labelsAndServicesLineUp() {
        assertEquals(
            listOf("Bing", "Built-in", "智谱", "豆包", "Tavily", "Exa", "SearXNG", "LinkUp", "Brave", "秘塔", "Ollama",
                "Perplexity", "Firecrawl", "Jina", "博查", "Grok", "Tinyfish", "Serper", "Custom JS"),
            SearchServiceOptions.TYPES.values.toList(),
        )
        assertEquals("Built-in", SearchServiceOptions.DEFAULT.displayName)
        val names = SearchServiceOptions.TYPES.keys.map { SearchService.getService(SearchServiceOptions.create(it)).name }
        assertEquals(
            listOf("Bing", "Built-in", "Zhipu", "Doubao", "Tavily", "Exa", "SearXNG", "LinkUp", "Brave", "Metaso", "Ollama",
                "Perplexity", "Firecrawl", "Jina", "Bocha", "Grok", "Tinyfish", "Serper", "Custom JS"),
            names,
        )
    }
}
