package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType

/**
 * Exa neural search and contents API.
 *
 * Plain queries ask for page text (bounded by the snippet cap when one is set). Any evidence
 * filter (publication-date window, include/exclude domains, content freshness) switches to
 * bounded text plus highlights, see [exaContentsSpec].
 */
object ExaSearchService : SearchService<SearchServiceOptions.ExaOptions> {
    private const val API = "https://api.exa.ai"
    private val freshnessRange = -1..720
    private val jsonType = "application/json".toMediaType()

    override val name: String = "Exa"

    @Composable
    override fun Description() = ApiKeyLink("https://dashboard.exa.ai/api-keys")

    override fun parameters(options: SearchServiceOptions.ExaOptions): InputSchema? = toolSchema {
        string("query", QUERY_HINT, required = true)
        string(
            "type",
            "Search type: fast (quick results), auto (default, balanced), deep (synthesized answer with citations)",
            oneOf = listOf("fast", "auto", "deep"),
        )
        string(
            "startPublishedDate",
            "Optional ISO-8601 publication date lower bound; results are published after this date",
        )
        string(
            "endPublishedDate",
            "Optional ISO-8601 publication date upper bound; results are published before this date",
        )
        stringArray("includeDomains", "Optional domains to include")
        stringArray("excludeDomains", "Optional domains to exclude")
        integer(
            "maxAgeHours",
            "Optional maximum age in hours for fetched page content; use only when content freshness matters",
            minimum = freshnessRange.first,
            maximum = freshnessRange.last,
        )
    }

    override fun scrapingParameters(options: SearchServiceOptions.ExaOptions): InputSchema? = toolSchema {
        string("url", URL_HINT, required = true)
        integer(
            "maxAgeHours",
            "Optional maximum age in hours for fetched page content",
            minimum = freshnessRange.first,
            maximum = freshnessRange.last,
        )
    }

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.ExaOptions,
    ): Result<SearchResult> = providerCall {
        val payload = buildSearchRequestBody(params, commonOptions.resultSize, commonOptions.snippetMaxChars)
        mapSearchResult(call("$API/search", payload, serviceOptions))
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.ExaOptions,
    ): Result<ScrapedResult> = providerCall {
        val payload = buildScrapeRequestBody(params, commonOptions.scrapeMaxChars)
        val data = call("$API/contents", payload, serviceOptions)
        ScrapedResult(
            urls = data.results.map {
                ScrapedResultUrl(
                    url = it.url,
                    content = it.text ?: "",
                    metadata = ScrapedResultMetadata(title = it.title, publishedDate = it.publishedDate),
                )
            },
        )
    }

    private suspend fun call(url: String, payload: JsonObject, options: SearchServiceOptions.ExaOptions): ExaData {
        val headers = mapOf("Authorization" to "Bearer " + rotatedKey(options.apiKey, options.id))
        val reply = send(jsonPost(url, payload, headers, jsonType))
        check(reply.ok) { "response failed #${reply.code}" }
        return try {
            reply.decoded<ExaData>()
        } catch (e: Exception) {
            error("Failed to decode response: ${reply.body}")
        }
    }

    /** Request body for /search. [snippetMaxChars] 0 means "no cap". */
    internal fun buildSearchRequestBody(
        params: JsonObject,
        resultSize: Int,
        snippetMaxChars: Int = 0,
    ): JsonObject {
        val query = params.requiredTextArg("query")
        val freshness = freshness(params)
        val filters = listOf("startPublishedDate", "endPublishedDate")
            .associateWith { key -> params.textArg(key)?.takeIf(String::isNotBlank) }
        val domains = listOf("includeDomains", "excludeDomains")
            .associateWith { key -> (params[key] as? JsonArray)?.let { params.textListArg(key) }?.takeIf { it.isNotEmpty() } }
        val evidence = freshness != null || filters.values.any { it != null } || domains.values.any { it != null }
        val spec = exaContentsSpec(snippetMaxChars, evidence)

        return buildJsonObject {
            put("query", query)
            put("numResults", resultSize)
            put("type", params.textArg("type") ?: "auto")
            filters.forEach { (key, value) -> if (value != null) put(key, value) }
            domains.forEach { (key, value) ->
                if (value != null) put(key, buildJsonArray { value.forEach { add(JsonPrimitive(it)) } })
            }
            put("contents", buildJsonObject {
                if (spec.unboundedText) {
                    put("text", true)
                } else {
                    put("text", charLimit(spec.textMaxCharacters))
                    if (spec.highlightMaxCharacters > 0) put("highlights", charLimit(spec.highlightMaxCharacters))
                }
                if (freshness != null) put("maxAgeHours", freshness)
            })
        }
    }

    /** Request body for /contents. [scrapeMaxChars] 0 keeps the historical 8000-character ask. */
    internal fun buildScrapeRequestBody(params: JsonObject, scrapeMaxChars: Int = 0): JsonObject {
        val url = params.requiredTextArg("url")
        return buildJsonObject {
            put("urls", buildJsonArray { add(JsonPrimitive(url)) })
            put("text", charLimit(exaScrapeMaxCharacters(scrapeMaxChars)))
            freshness(params)?.let { put("maxAgeHours", it) }
        }
    }

    internal fun mapSearchResult(data: ExaData): SearchResult = SearchResult(
        answer = data.output?.content,
        items = data.results.map {
            SearchResult.SearchResultItem(
                title = it.title,
                url = it.url,
                text = it.text ?: "",
                publishedDate = it.publishedDate,
                highlights = it.highlights.orEmpty(),
            )
        },
        images = data.results.mapNotNull { r -> r.image?.takeIf { it.isNotBlank() } },
    )

    private fun charLimit(limit: Int) = buildJsonObject { put("maxCharacters", limit) }

    /** maxAgeHours when it is an integer inside the documented range, else null. */
    private fun freshness(params: JsonObject): Int? =
        (params["maxAgeHours"] as? JsonPrimitive)?.intOrNull?.takeIf { it in freshnessRange }

    @Serializable
    internal data class ExaData(
        val results: List<ExaResult>,
        val output: ExaOutput? = null,
    )

    @Serializable
    internal data class ExaOutput(val content: String? = null)

    @Serializable
    internal data class ExaResult(
        val id: String,
        val title: String,
        val url: String,
        val publishedDate: String? = null,
        val text: String? = null,
        val highlights: List<String>? = null,
        val image: String? = null,
    )
}
