package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType

/**
 * Volcengine "search infinity" API behind Doubao. Two modes with different endpoints and
 * envelopes: [DoubaoSearchMode.GLOBAL] (documents made of text/image snippets) and
 * [DoubaoSearchMode.CUSTOM] (plain web results with snippet/summary).
 */
object DoubaoSearchService : SearchService<SearchServiceOptions.DoubaoOptions> {
    private const val API = "https://open.feedcoopapi.com/search_api/"
    private val jsonType = "application/json".toMediaType()

    override val name: String = "Doubao"

    @Composable
    override fun Description() {
        val opener = LocalUriHandler.current
        TextButton(onClick = { opener.openUri("https://console.volcengine.com/search-infinity/api-key") }) {
            Text("豆包搜索 API Key")
        }
    }

    override fun parameters(options: SearchServiceOptions.DoubaoOptions): InputSchema = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.DoubaoOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.DoubaoOptions,
    ): Result<SearchResult> = providerCall {
        val query = params.requiredTextArg("query")
        val (path, payload) = when (serviceOptions.mode) {
            DoubaoSearchMode.GLOBAL -> "global_search" to buildJsonObject {
                put("Query", query)
                put("DocCount", commonOptions.resultSize.coerceIn(1, 20))
                put("MaxSnippetLength", 300)
                put("MaxImageCountPerDoc", 1)
            }
            DoubaoSearchMode.CUSTOM -> "web_search" to buildJsonObject {
                put("Query", query)
                put("SearchType", "web")
                put("Count", commonOptions.resultSize.coerceIn(1, 50))
                put("QueryControl", buildJsonObject { put("QueryRewrite", false) })
            }
        }
        val headers = mapOf("Authorization" to "Bearer " + rotatedKey(serviceOptions.apiKey, serviceOptions.id))
        val reply = send(jsonPost(API + path, payload, headers, jsonType))
        check(reply.ok) { "Doubao search failed #${reply.code}: ${reply.body}" }
        parseResponse(serviceOptions.mode, reply.body)
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.DoubaoOptions,
    ): Result<ScrapedResult> = scrapeUnsupported("Doubao")

    /** Maps a raw response body of the given [mode]; API-level errors become exceptions. */
    internal fun parseResponse(mode: DoubaoSearchMode, responseBody: String): SearchResult = when (mode) {
        DoubaoSearchMode.GLOBAL -> {
            val envelope = SearchService.json.decodeFromString<Envelope<GlobalPayload>>(responseBody)
            val payload = envelope.unwrap()
            val code = payload.errorCode
            if (code != null && code != 0) error(payload.errorMsg ?: "Doubao API error #$code")
            SearchResult(
                items = payload.documents.map { doc ->
                    SearchResult.SearchResultItem(
                        title = doc.title,
                        url = doc.url,
                        text = doc.parts.mapNotNull { it.text }.joinToString("\n"),
                    )
                },
                images = payload.documents.flatMap { doc -> doc.parts.mapNotNull { it.image?.url } }.distinct(),
            )
        }
        DoubaoSearchMode.CUSTOM -> {
            val payload = SearchService.json.decodeFromString<Envelope<CustomPayload>>(responseBody).unwrap()
            SearchResult(
                items = payload.webResults.map { hit ->
                    SearchResult.SearchResultItem(
                        title = hit.title,
                        url = hit.url,
                        text = hit.summary?.takeIf { it.isNotBlank() } ?: hit.snippet ?: "",
                    )
                },
            )
        }
    }

    private fun <T> Envelope<T>.unwrap(): T {
        meta.error?.let { error(it.message ?: it.code ?: "Doubao API error") }
        return result ?: error("Doubao response does not contain Result")
    }

    @Serializable
    private class Envelope<T>(
        @SerialName("ResponseMetadata") val meta: Meta = Meta(),
        @SerialName("Result") val result: T? = null,
    )

    @Serializable
    private class Meta(@SerialName("Error") val error: Failure? = null)

    @Serializable
    private class Failure(@SerialName("Code") val code: String? = null, @SerialName("Message") val message: String? = null)

    @Serializable
    private class GlobalPayload(
        @SerialName("Documents") val documents: List<Document> = emptyList(),
        @SerialName("ErrorCode") val errorCode: Int? = null,
        @SerialName("ErrorMsg") val errorMsg: String? = null,
    )

    @Serializable
    private class Document(
        @SerialName("Url") val url: String,
        @SerialName("Title") val title: String,
        @SerialName("Snippet") val parts: List<Part> = emptyList(),
    )

    @Serializable
    private class Part(@SerialName("Text") val text: String? = null, @SerialName("Image") val image: Picture? = null)

    @Serializable
    private class Picture(@SerialName("ImageUrl") val url: String? = null)

    @Serializable
    private class CustomPayload(@SerialName("WebResults") val webResults: List<WebHit> = emptyList())

    @Serializable
    private class WebHit(
        @SerialName("Title") val title: String,
        @SerialName("Url") val url: String,
        @SerialName("Snippet") val snippet: String? = null,
        @SerialName("Summary") val summary: String? = null,
    )
}
