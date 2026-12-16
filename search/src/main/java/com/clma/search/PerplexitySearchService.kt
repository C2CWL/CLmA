package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Perplexity Search API. Optional token budgets are sent only when positive. */
object PerplexitySearchService : SearchService<SearchServiceOptions.PerplexityOptions> {
    override val name: String = "Perplexity"

    @Composable
    override fun Description() = ApiKeyLink("https://www.perplexity.ai/settings/api")

    override fun parameters(options: SearchServiceOptions.PerplexityOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.PerplexityOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.PerplexityOptions,
    ): Result<SearchResult> = providerCall {
        check(serviceOptions.apiKey.isNotBlank()) { "Perplexity API key is required" }
        val payload = buildJsonObject {
            put("query", params.requiredTextArg("query"))
            put("max_results", commonOptions.resultSize)
            serviceOptions.maxTokens?.takeIf { it > 0 }?.let { put("max_tokens", it) }
            serviceOptions.maxTokensPerPage?.takeIf { it > 0 }?.let { put("max_tokens_per_page", it) }
        }
        val headers = mapOf(
            "Authorization" to "Bearer ${serviceOptions.apiKey}",
            "Content-Type" to "application/json",
        )
        val reply = send(jsonPost("https://api.perplexity.ai/search", payload, headers))
        check(reply.ok) { "response failed #${reply.code}: ${reply.body}" }
        val answer = reply.decoded<Answer>()
        val items = answer.results.mapNotNull { hit ->
            val title = hit.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val url = hit.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            SearchResult.SearchResultItem(title = title, url = url, text = hit.snippet ?: hit.text ?: "")
        }.take(commonOptions.resultSize)
        SearchResult(answer = answer.answer, items = items)
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.PerplexityOptions,
    ): Result<ScrapedResult> = scrapeUnsupported("Perplexity")

    @Serializable
    private class Answer(val answer: String? = null, val results: List<Hit> = emptyList())

    @Serializable
    private class Hit(
        val title: String? = null,
        val url: String? = null,
        val snippet: String? = null,
        val text: String? = null,
    )
}
