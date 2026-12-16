package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.search.extract.ExtractMode
import com.clma.search.extract.ScrapeSchema
import com.clma.search.extract.WebExtractor
import com.clma.search.net.hostIsBlockedLiteral
import com.clma.search.net.withEgressGuard
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URLEncoder
import java.util.Locale

/**
 * Key-less provider: searches by reading Bing's result page, and scrapes pages directly
 * (through the egress guard) with the local [WebExtractor].
 */
object BingSearchService : SearchService<SearchServiceOptions.BingLocalOptions> {
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val PAGE_TIMEOUT_MS = 5_000
    private const val EXTRACT_MAX_CHARS = 32 * 1024

    override val name: String = "Bing"

    @Composable
    override fun Description() {
        Text(stringResource(R.string.bing_desc))
    }

    override fun parameters(options: SearchServiceOptions.BingLocalOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.BingLocalOptions): InputSchema? = toolSchema {
        string("url", ScrapeSchema.URL_DESCRIPTION, required = true)
        string("mode", ScrapeSchema.MODE_DESCRIPTION)
    }

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.BingLocalOptions,
    ): Result<SearchResult> = providerCall {
        val query = params.requiredTextArg("query")
        val items = resultItems(fetchResultPage(query))
        require(items.isNotEmpty()) { "Search failed: no results found" }
        SearchResult(items = items)
    }

    private fun fetchResultPage(query: String): Document {
        val locale = Locale.getDefault()
        return Jsoup.connect("https://www.bing.com/search?q=" + URLEncoder.encode(query, "UTF-8"))
            .userAgent(DESKTOP_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
            .header("Accept-Language", "${locale.language}-${locale.country},${locale.language}")
            .header("Accept-Encoding", "gzip, deflate, sdch")
            .header("Accept-Charset", "utf-8")
            .header("Connection", "keep-alive")
            .referrer("https://www.bing.com/")
            .cookie("SRCHHPGUSR", "ULSR=1")
            .timeout(PAGE_TIMEOUT_MS)
            .get()
    }

    /** One item per organic result block: heading text, heading link, caption paragraph. */
    internal fun resultItems(page: Document): List<SearchResult.SearchResultItem> =
        page.select("li.b_algo").map { block ->
            SearchResult.SearchResultItem(
                title = block.select("h2").text(),
                url = block.select("h2 > a").attr("href"),
                text = block.select(".b_caption p").text(),
            )
        }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.BingLocalOptions,
    ): Result<ScrapedResult> = providerCall {
        val url = params.textArg("url")?.trim()
        require(!url.isNullOrBlank()) { "url is required" }
        require(url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
            "url must be an absolute http(s) URL"
        }
        require(!hostIsBlockedLiteral(url.toHttpUrlOrNull()?.host)) { "blocked_private_address: $url" }
        val mode = when (params.textArg("mode")?.lowercase()) {
            "text" -> ExtractMode.TEXT
            "links" -> ExtractMode.LINKS
            "metadata" -> ExtractMode.METADATA
            else -> ExtractMode.ARTICLE
        }
        val request = Request.Builder().url(url).header("User-Agent", ScrapeSchema.DEFAULT_USER_AGENT).get().build()
        SearchService.httpClient.withEgressGuard().newCall(request).execute().use { response ->
            require(response.isSuccessful) { "HTTP ${response.code} from $url" }
            val page = WebExtractor.extract(
                html = boundedBody(response, SCRAPE_BODY_CAP),
                baseUrl = url,
                mode = mode,
                maxChars = EXTRACT_MAX_CHARS,
                startIndex = 0,
            )
            require(page.text.isNotBlank() || mode != ExtractMode.ARTICLE) { "no readable content extracted from $url" }
            ScrapedResult(
                urls = listOf(
                    ScrapedResultUrl(
                        url = url,
                        content = page.text,
                        metadata = ScrapedResultMetadata(title = page.title, description = page.description, language = page.language),
                    ),
                ),
            )
        }
    }
}
