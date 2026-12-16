package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import androidx.compose.material3.Text
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType

/** Metaso (秘塔) web page search. Search only. */
object MetasoSearchService : SearchService<SearchServiceOptions.MetasoOptions> {
    private const val SITE = "https://metaso.cn/"

    override val name: String = "Metaso"

    @Composable
    override fun Description() {
        val label = buildAnnotatedString {
            append("秘塔搜索: ")
            withLink(LinkAnnotation.Url(SITE)) { append(SITE) }
        }
        Text(label)
    }

    override fun parameters(options: SearchServiceOptions.MetasoOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.MetasoOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.MetasoOptions,
    ): Result<SearchResult> = providerCall {
        val payload = buildJsonObject {
            put("q", params.requiredTextArg("query"))
            put("scope", "webpage")
            put("size", commonOptions.resultSize)
            put("includeSummary", false)
        }
        val headers = mapOf(
            "Authorization" to "Bearer ${serviceOptions.apiKey}",
            "Accept" to "application/json",
            "Content-Type" to "application/json",
        )
        val reply = send(jsonPost("${SITE}api/v1/search", payload, headers, "application/json".toMediaType()))
        check(reply.ok) { "Search request failed with code ${reply.code}: ${reply.body}" }
        val pages = try {
            reply.decoded<Listing>().webpages
        } catch (e: Exception) {
            error("Failed to decode response: ${reply.body}")
        }
        SearchResult(items = pages.map { SearchResult.SearchResultItem(title = it.title, url = it.link, text = it.snippet ?: "") })
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.MetasoOptions,
    ): Result<ScrapedResult> = scrapeUnsupported("Metaso")

    @Serializable
    private class Listing(val webpages: List<Page>)

    @Serializable
    private class Page(val title: String, val link: String, val snippet: String? = null)
}
