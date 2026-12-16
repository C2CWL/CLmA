package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType

/** Ollama cloud web_search / web_fetch. The API accepts 5..10 results per search. */
object OllamaSearchService : SearchService<SearchServiceOptions.OllamaOptions> {
    private const val API = "https://ollama.com/api"
    private val resultWindow = 5..10
    private val jsonType = "application/json".toMediaType()

    override val name: String = "Ollama"

    @Composable
    override fun Description() = ApiKeyLink("https://ollama.com/settings/keys")

    override fun parameters(options: SearchServiceOptions.OllamaOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.OllamaOptions): InputSchema? = urlSchema()

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.OllamaOptions,
    ): Result<SearchResult> = providerCall {
        val payload = buildJsonObject {
            put("query", params.requiredTextArg("query"))
            put("max_results", commonOptions.resultSize.coerceIn(resultWindow))
        }
        val reply = send(jsonPost("$API/web_search", payload, auth(serviceOptions), jsonType))
        check(reply.ok) { "Ollama search failed with code ${reply.code}: ${reply.message}" }
        SearchResult(
            items = reply.decoded<Found>().results.map {
                SearchResult.SearchResultItem(title = it.title, url = it.url, text = it.content)
            },
        )
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.OllamaOptions,
    ): Result<ScrapedResult> = providerCall {
        val url = params.requiredTextArg("url")
        val reply = send(jsonPost("$API/web_fetch", buildJsonObject { put("url", url) }, auth(serviceOptions), jsonType))
        check(reply.ok) { "response failed for url $url #${reply.code}" }
        val page = reply.decoded<Fetched>()
        ScrapedResult(
            urls = listOf(ScrapedResultUrl(url = url, content = page.content, metadata = ScrapedResultMetadata(title = page.title))),
        )
    }

    private fun auth(options: SearchServiceOptions.OllamaOptions) =
        mapOf("Authorization" to "Bearer ${options.apiKey}")

    @Serializable
    private class Found(val results: List<Hit>)

    @Serializable
    private class Hit(val title: String, val url: String, val content: String)

    @Serializable
    private class Fetched(val title: String, val content: String)
}
