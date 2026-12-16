package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

/** Firecrawl v2: web/news search and single-page markdown scrape. The key is optional. */
object FirecrawlSearchService : SearchService<SearchServiceOptions.FirecrawlOptions> {
    private const val API = "https://api.firecrawl.dev/v2"
    /** Accept cached page copies up to two days old. */
    private const val CACHE_AGE_MS = 172_800_000

    override val name: String = "Firecrawl"

    @Composable
    override fun Description() = ApiKeyLink("https://docs.firecrawl.dev/features/search")

    override fun parameters(options: SearchServiceOptions.FirecrawlOptions): InputSchema? = toolSchema {
        string("query", "Search query string", required = true)
        stringArray("sources", "Optional list of sources: `web`, `news`, default value is `web`")
        stringArray(
            "categories",
            "Optional list of categories to filter search results by: `github`, `research`, empty value means no filtering, default value is empty",
        )
    }

    override fun scrapingParameters(options: SearchServiceOptions.FirecrawlOptions): InputSchema? = toolSchema {
        string("url", "URL to scrape", required = true)
        boolean("onlyMainContent", "Whether to only scrape main content, default is true")
    }

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.FirecrawlOptions,
    ): Result<SearchResult> = providerCall {
        val query = params.requiredTextArg("query")
        val payload = buildJsonObject {
            put("query", query)
            put("limit", commonOptions.resultSize)
            for (key in listOf("sources", "categories")) {
                val values = looseList(params, key)
                if (!values.isNullOrEmpty()) put(key, buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
            }
        }
        val reply = send(jsonPost("$API/search", payload, headers(serviceOptions)))
        check(reply.ok) { "response failed #${reply.code}" }
        val root = SearchService.json.parseToJsonElement(reply.body) as JsonObject
        val data = root["data"] as? JsonObject ?: error("empty response data")
        val found = SearchService.json.decodeFromJsonElement<Found>(data)
        val items = found.web.orEmpty().map {
            SearchResult.SearchResultItem(title = it.title, url = it.url, text = it.description)
        } + found.news.orEmpty().map {
            SearchResult.SearchResultItem(title = it.title, url = it.url, text = it.snippet + "\n" + it.date)
        }
        SearchResult(items = items)
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.FirecrawlOptions,
    ): Result<ScrapedResult> = providerCall {
        val url = params.requiredTextArg("url")
        val payload = buildJsonObject {
            put("url", url)
            put("onlyMainContent", params.textArg("onlyMainContent")?.toBoolean() ?: true)
            put("maxAge", CACHE_AGE_MS)
            put("parsers", JsonArray(emptyList()))
            put("formats", buildJsonArray { add(JsonPrimitive("markdown")) })
        }
        val reply = send(jsonPost("$API/scrape", payload, headers(serviceOptions)))
        check(reply.ok) { "response failed #${reply.code}" }
        val root = SearchService.json.parseToJsonElement(reply.body) as JsonObject
        val succeeded = (root["success"] as? JsonPrimitive)?.contentOrNull?.toBoolean() ?: false
        check(succeeded) { "scrape request failed" }
        val data = root["data"] as? JsonObject ?: error("empty response data")
        val markdown = (data["markdown"] as? JsonPrimitive)?.contentOrNull ?: ""
        ScrapedResult(urls = listOf(ScrapedResultUrl(url = url, content = markdown)))
    }

    /** An array of strings, or a comma-separated string; blank entries dropped. */
    private fun looseList(params: JsonObject, key: String): List<String>? = when (val raw = params[key]) {
        is JsonArray -> params.textListArg(key)
        is JsonPrimitive -> raw.contentOrNull?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)
        else -> null
    }

    private fun headers(options: SearchServiceOptions.FirecrawlOptions): Map<String, String> = buildMap {
        put("Content-Type", "application/json")
        if (options.apiKey.isNotBlank()) put("Authorization", "Bearer ${options.apiKey}")
    }

    @Serializable
    private class Found(val web: List<WebHit>? = null, val news: List<NewsHit>? = null)

    @Serializable
    private class WebHit(val url: String, val title: String, val description: String)

    @Serializable
    private class NewsHit(val title: String, val url: String, val snippet: String, val date: String)
}
