package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Tavily: search with a synthesized answer and images; extraction of a single page. */
object TavilySearchService : SearchService<SearchServiceOptions.TavilyOptions> {
    private const val API = "https://api.tavily.com"
    private val topics = listOf("general", "news", "finance")

    override val name: String = "Tavily"

    @Composable
    override fun Description() = ApiKeyLink("https://app.tavily.com/home")

    override fun parameters(options: SearchServiceOptions.TavilyOptions): InputSchema? = toolSchema {
        string("query", QUERY_HINT, required = true)
        string("topic", "search topic (one of `general`, `news`, `finance`)", oneOf = topics)
    }

    override fun scrapingParameters(options: SearchServiceOptions.TavilyOptions): InputSchema? = urlSchema()

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.TavilyOptions,
    ): Result<SearchResult> = providerCall {
        val query = params.requiredTextArg("query")
        val topic = params.textArg("topic") ?: "general"
        require(topic in topics) { "topic must be one of `general`, `news`, `finance`" }
        val payload = buildJsonObject {
            put("query", query)
            put("max_results", commonOptions.resultSize)
            put("search_depth", serviceOptions.depth.ifEmpty { "advanced" })
            put("topic", topic)
            put("include_answer", "advanced")
            put("include_images", true)
        }
        val reply = send(jsonPost("$API/search", payload, auth(serviceOptions)))
        check(reply.ok) { "response failed #${reply.code}" }
        val parsed = reply.decoded<Found>()
        SearchResult(
            answer = parsed.answer,
            items = parsed.results.map { SearchResult.SearchResultItem(title = it.title, url = it.url, text = it.content) },
            images = parsed.images,
        )
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.TavilyOptions,
    ): Result<ScrapedResult> = providerCall {
        val url = params.requiredTextArg("url")
        val payload = buildJsonObject { put("urls", buildJsonArray { add(JsonPrimitive(url)) }) }
        val reply = send(jsonPost("$API/extract", payload, auth(serviceOptions)))
        check(reply.ok) { "response failed #${reply.code}" }
        ScrapedResult(urls = reply.decoded<Extracted>().results.map { ScrapedResultUrl(url = it.url, content = it.raw) })
    }

    private fun auth(options: SearchServiceOptions.TavilyOptions) =
        mapOf("Authorization" to "Bearer " + rotatedKey(options.apiKey, options.id))

    @Serializable
    private class Found(
        val answer: String? = null,
        val images: List<String> = emptyList(),
        val results: List<Hit>,
    )

    @Serializable
    private class Hit(val title: String, val url: String, val content: String)

    @Serializable
    private class Extracted(val results: List<Page>)

    @Serializable
    private class Page(val url: String, @SerialName("raw_content") val raw: String)
}
