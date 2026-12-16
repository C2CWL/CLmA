package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType

/** Bocha web search. The API wraps results in its own {code, msg, data} envelope. */
object BochaSearchService : SearchService<SearchServiceOptions.BochaOptions> {
    override val name: String = "Bocha"

    @Composable
    override fun Description() = ApiKeyLink("https://open.bochaai.com/")

    override fun parameters(options: SearchServiceOptions.BochaOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.BochaOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.BochaOptions,
    ): Result<SearchResult> = providerCall {
        val payload = buildJsonObject {
            put("query", params.requiredTextArg("query"))
            put("summary", serviceOptions.summary)
            put("count", commonOptions.resultSize)
        }
        val request = jsonPost(
            url = "https://api.bochaai.com/v1/web-search",
            payload = payload,
            headers = mapOf(
                "Authorization" to "Bearer ${serviceOptions.apiKey}",
                "Content-Type" to "application/json",
            ),
            mediaType = "application/json".toMediaType(),
        )
        val reply = send(request)
        check(reply.ok) { "response failed #${reply.code}" }
        val envelope = try {
            reply.decoded<Envelope>()
        } catch (e: Exception) {
            error("Failed to decode response: ${reply.body}")
        }
        check(envelope.code == 200) { "Bocha API error: ${envelope.msg ?: "Unknown error"}" }
        SearchResult(
            items = envelope.data?.webPages?.value.orEmpty().map {
                SearchResult.SearchResultItem(title = it.name, url = it.url, text = it.summary ?: it.snippet)
            },
        )
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.BochaOptions,
    ): Result<ScrapedResult> = scrapeUnsupported("Bocha")

    @Serializable
    private class Envelope(val code: Int, val msg: String? = null, val data: Payload? = null)

    @Serializable
    private class Payload(val webPages: Pages? = null)

    @Serializable
    private class Pages(val value: List<WebPage> = emptyList())

    @Serializable
    private class WebPage(val name: String, val url: String, val snippet: String, val summary: String? = null)
}
