package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Jina search (s.jina.ai) and reader (r.jina.ai); both endpoints are user-configurable. */
object JinaSearchService : SearchService<SearchServiceOptions.JinaOptions> {
    private const val FALLBACK_SEARCH = "https://s.jina.ai/"
    private const val FALLBACK_READER = "https://r.jina.ai/"

    override val name: String = "Jina"

    @Composable
    override fun Description() = ApiKeyLink("https://jina.ai/")

    override fun parameters(options: SearchServiceOptions.JinaOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.JinaOptions): InputSchema? = urlSchema()

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.JinaOptions,
    ): Result<SearchResult> = providerCall {
        val payload = buildJsonObject { put("q", params.requiredTextArg("query")) }
        val endpoint = serviceOptions.searchUrl.ifBlank { FALLBACK_SEARCH }
        val reply = send(jsonPost(endpoint, payload, headers(serviceOptions)))
        check(reply.ok) { "response failed #${reply.code}" }
        SearchResult(
            items = reply.decoded<Listing>().data.take(commonOptions.resultSize).map {
                SearchResult.SearchResultItem(title = it.title, url = it.url, text = it.description)
            },
        )
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.JinaOptions,
    ): Result<ScrapedResult> = providerCall {
        val url = params.requiredTextArg("url")
        val endpoint = serviceOptions.scrapeUrl.ifBlank { FALLBACK_READER }
        val reply = send(
            jsonPost(
                endpoint,
                buildJsonObject { put("url", url) },
                headers(serviceOptions) + ("X-Return-Format" to "markdown"),
            )
        )
        check(reply.ok) { "response failed for url $url #${reply.code}" }
        val page = reply.decoded<Reading>().data
        ScrapedResult(
            urls = listOf(
                ScrapedResultUrl(
                    url = page.url,
                    content = page.content,
                    metadata = ScrapedResultMetadata(title = page.title, description = page.description),
                )
            )
        )
    }

    private fun headers(options: SearchServiceOptions.JinaOptions) = mapOf(
        "Authorization" to "Bearer ${options.apiKey}",
        "Accept" to "application/json",
        "Content-Type" to "application/json",
    )

    @Serializable
    private class Listing(val data: List<Entry>)

    @Serializable
    private class Entry(val title: String, val url: String, val description: String)

    @Serializable
    private class Reading(val data: Article)

    @Serializable
    private class Article(val title: String, val url: String, val content: String, val description: String = "")
}
