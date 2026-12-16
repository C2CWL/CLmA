package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import java.net.URLEncoder

/** Tinyfish search (GET) and fetch (POST, markdown). Uses the key as entered. */
object TinyfishSearchService : SearchService<SearchServiceOptions.TinyfishOptions> {
    override val name: String = "Tinyfish"

    @Composable
    override fun Description() = ApiKeyLink("https://agent.tinyfish.ai/api-keys")

    override fun parameters(options: SearchServiceOptions.TinyfishOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.TinyfishOptions): InputSchema? = urlSchema()

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.TinyfishOptions,
    ): Result<SearchResult> = providerCall {
        val query = params.requiredTextArg("query")
        val request = Request.Builder()
            .url("https://api.search.tinyfish.ai?query=" + URLEncoder.encode(query, "UTF-8"))
            .addHeader("X-API-Key", serviceOptions.apiKey)
            .build()
        val reply = send(request)
        check(reply.ok) { "Tinyfish search failed with code ${reply.code}: ${reply.message}" }
        SearchResult(
            answer = null,
            items = reply.decoded<Found>().results.map {
                SearchResult.SearchResultItem(title = it.title, url = it.url, text = it.snippet)
            },
        )
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.TinyfishOptions,
    ): Result<ScrapedResult> = providerCall {
        val url = params.requiredTextArg("url")
        val payload = buildJsonObject {
            put("urls", buildJsonArray { add(JsonPrimitive(url)) })
            put("format", "markdown")
        }
        val reply = send(
            jsonPost(
                url = "https://api.fetch.tinyfish.ai",
                payload = payload,
                headers = mapOf("X-API-Key" to serviceOptions.apiKey),
                mediaType = "application/json".toMediaType(),
            )
        )
        check(reply.ok) { "Tinyfish fetch failed with code ${reply.code}: ${reply.message}" }
        ScrapedResult(
            urls = reply.decoded<Fetched>().results.map {
                ScrapedResultUrl(
                    url = it.url,
                    content = it.text ?: "",
                    metadata = ScrapedResultMetadata(title = it.title, description = it.description, language = it.language),
                )
            },
        )
    }

    @Serializable
    private class Found(val results: List<Hit> = emptyList())

    @Serializable
    private class Hit(val title: String, val url: String, val snippet: String = "")

    @Serializable
    private class Fetched(val results: List<Doc> = emptyList())

    @Serializable
    private class Doc(
        val url: String,
        val title: String? = null,
        val description: String? = null,
        val language: String? = null,
        val text: String? = null,
    )
}
