package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import okhttp3.Request
import java.net.URLEncoder

/** Brave Search web results. Search only; uses the key as entered (no rotation). */
object BraveSearchService : SearchService<SearchServiceOptions.BraveOptions> {
    override val name: String = "Brave"

    @Composable
    override fun Description() = ApiKeyLink("https://api.search.brave.com/")

    override fun parameters(options: SearchServiceOptions.BraveOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.BraveOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.BraveOptions,
    ): Result<SearchResult> = providerCall {
        val query = params.requiredTextArg("query")
        val endpoint = "https://api.search.brave.com/res/v1/web/search?q=" +
            URLEncoder.encode(query, "UTF-8") + "&count=" + commonOptions.resultSize
        val reply = send(
            Request.Builder()
                .url(endpoint)
                .addHeader("Accept", "application/json")
                .addHeader("X-Subscription-Token", serviceOptions.apiKey)
                .build()
        )
        check(reply.ok) { "Brave search failed with code ${reply.code}: ${reply.message}" }
        val hits = reply.decoded<Envelope>().web?.results.orEmpty()
        SearchResult(
            answer = null,
            items = hits.map { SearchResult.SearchResultItem(title = it.title, url = it.url, text = it.description ?: "") },
        )
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.BraveOptions,
    ): Result<ScrapedResult> = scrapeUnsupported("Brave")

    @Serializable
    private class Envelope(val web: Section? = null)

    @Serializable
    private class Section(val results: List<Hit>? = null)

    @Serializable
    private class Hit(val title: String, val url: String, val description: String? = null)
}
