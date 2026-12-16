package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** LinkUp: sourced-answer search and markdown page fetch. */
object LinkUpService : SearchService<SearchServiceOptions.LinkUpOptions> {
    private const val API = "https://api.linkup.so/v1"

    override val name: String = "LinkUp"

    @Composable
    override fun Description() = ApiKeyLink("https://www.linkup.so/")

    override fun parameters(options: SearchServiceOptions.LinkUpOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.LinkUpOptions): InputSchema? = urlSchema()

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.LinkUpOptions,
    ): Result<SearchResult> = providerCall {
        val payload = buildJsonObject {
            put("q", params.requiredTextArg("query"))
            put("depth", serviceOptions.depth)
            put("outputType", "sourcedAnswer")
            put("includeImages", "false")
        }
        val reply = send(jsonPost("$API/search", payload, headers(serviceOptions)))
        check(reply.ok) { "response failed #${reply.code}: ${reply.body}" }
        val answer = reply.decoded<Answer>()
        SearchResult(
            answer = answer.answer,
            items = answer.sources.take(commonOptions.resultSize).map {
                SearchResult.SearchResultItem(title = it.name, url = it.url, text = it.snippet)
            },
        )
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.LinkUpOptions,
    ): Result<ScrapedResult> = providerCall {
        val url = params.requiredTextArg("url")
        val payload = buildJsonObject {
            put("url", url)
            put("includeRawHtml", false)
            put("renderJs", false)
            put("extractImages", false)
        }
        val reply = send(jsonPost("$API/fetch", payload, headers(serviceOptions)))
        check(reply.ok) { "response failed #${reply.code}: ${reply.body}" }
        ScrapedResult(urls = listOf(ScrapedResultUrl(url = url, content = reply.decoded<Fetched>().markdown)))
    }

    private fun headers(options: SearchServiceOptions.LinkUpOptions) = mapOf(
        "Authorization" to "Bearer " + rotatedKey(options.apiKey, options.id),
        "Content-Type" to "application/json",
    )

    @Serializable
    private class Answer(val answer: String, val sources: List<Source>)

    @Serializable
    private class Source(val name: String, val url: String, val snippet: String)

    @Serializable
    private class Fetched(val markdown: String)
}
