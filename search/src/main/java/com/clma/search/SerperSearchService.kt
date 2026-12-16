package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Serper (Google results API). Answer comes from the answer box, else the knowledge graph. */
object SerperSearchService : SearchService<SearchServiceOptions.SerperOptions> {
    override val name: String = "Serper"

    @Composable
    override fun Description() = ApiKeyLink("https://serper.dev/api-keys")

    override fun parameters(options: SearchServiceOptions.SerperOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.SerperOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.SerperOptions,
    ): Result<SearchResult> = providerCall {
        val payload = buildJsonObject {
            put("q", params.requiredTextArg("query"))
            put("num", commonOptions.resultSize)
        }
        val headers = mapOf(
            "X-API-KEY" to rotatedKey(serviceOptions.apiKey, serviceOptions.id),
            "Content-Type" to "application/json",
        )
        val reply = send(jsonPost("https://google.serper.dev/search", payload, headers))
        check(reply.ok) { "Serper search failed with code ${reply.code}: ${reply.message}" }
        val page = reply.decoded<Page>()
        SearchResult(
            answer = page.answerBox?.answer ?: page.answerBox?.snippet ?: page.knowledgeGraph?.description,
            items = page.organic.map { SearchResult.SearchResultItem(title = it.title, url = it.link, text = it.snippet ?: "") },
        )
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.SerperOptions,
    ): Result<ScrapedResult> = scrapeUnsupported("Serper")

    @Serializable
    private class Page(
        val answerBox: Box? = null,
        val knowledgeGraph: Graph? = null,
        val organic: List<Link> = emptyList(),
    )

    @Serializable
    private class Box(val answer: String? = null, val snippet: String? = null)

    @Serializable
    private class Graph(val description: String? = null)

    @Serializable
    private class Link(val title: String, val link: String, val snippet: String? = null)
}
