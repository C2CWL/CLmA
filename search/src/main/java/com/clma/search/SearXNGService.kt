package com.clma.search

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.clma.ai.core.InputSchema
import com.clma.search.SearchResult.SearchResultItem
import com.clma.search.SearchService.Companion.httpClient
import com.clma.search.SearchService.Companion.json
import com.clma.search.extract.ExtractMode
import com.clma.search.extract.ScrapeSchema
import com.clma.search.extract.WebExtractor
import com.clma.search.net.hostIsBlockedLiteral
import com.clma.search.net.withEgressGuard
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.IOException

private const val SEARCH_RESPONSE_LIMIT = 2 * 1024 * 1024

object SearXNGService : SearchService<SearchServiceOptions.SearXNGOptions> {
    override val name: String = "SearXNG"

    @Composable
    override fun Description() {
        Text(stringResource(R.string.searxng_desc_1))
        Text(stringResource(R.string.searxng_desc_2))
    }

    override fun parameters(options: SearchServiceOptions.SearXNGOptions): InputSchema? =
        InputSchema.Obj(
            properties = buildJsonObject {
                put("query", buildJsonObject {
                    put("type", "string")
                    put("description", "search keyword")
                })
            },
            required = listOf("query")
        )

    override fun scrapingParameters(options: SearchServiceOptions.SearXNGOptions): InputSchema? =
        InputSchema.Obj(
            properties = buildJsonObject {
                put("url", buildJsonObject {
                    put("type", "string")
                    put("description", ScrapeSchema.URL_DESCRIPTION)
                })
                put("mode", buildJsonObject {
                    put("type", "string")
                    put("description", ScrapeSchema.MODE_DESCRIPTION)
                })
            },
            required = listOf("url"),
        )

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.SearXNGOptions
    ): Result<SearchResult> = withContext(Dispatchers.IO) {
        val request = try {
            val query = (params["query"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            require(!query.isNullOrBlank()) { "A SearXNG query is required" }
            searXngSearchRequest(serviceOptions, query)
        } catch (e: IllegalArgumentException) {
            return@withContext Result.failure(e)
        }
        try {
            httpClient.searXngSearchClient(request).newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("SearXNG request failed with HTTP ${response.code}"))
                }
                val body = response.body.source()
                if (body.request(SEARCH_RESPONSE_LIMIT.toLong() + 1L)) {
                    return@withContext Result.failure(IOException("SearXNG response exceeded the size limit"))
                }
                val parsed = try {
                    json.decodeFromString<SearXNGResponse>(body.readUtf8())
                } catch (_: SerializationException) {
                    return@withContext Result.failure(IOException("SearXNG returned invalid search results"))
                }
                Result.success(SearchResult(items = parsed.results.take(commonOptions.resultSize.coerceAtLeast(0)).map {
                    SearchResultItem(title = it.title, url = it.url, text = it.content)
                }))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // HTTP and decoder exceptions can contain the requested URI or private response data.
            Result.failure(IOException("Unable to complete the SearXNG request"))
        }
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.SearXNGOptions
    ): Result<ScrapedResult> = withContext(Dispatchers.IO) {
        try {
            val url = params["url"]?.jsonPrimitive?.contentOrNull?.trim()
            require(!url.isNullOrBlank()) { "url is required" }
            require(url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                "url must be an absolute http(s) URL"
            }
            val target = requireNotNull(url.toHttpUrlOrNull()?.takeIf {
                it.encodedUsername.isEmpty() && it.encodedPassword.isEmpty()
            }) { "url must be a valid http(s) URL without credentials" }
            if (hostIsBlockedLiteral(target.host)) return@withContext Result.failure(IOException("blocked_private_address"))
            val mode = when (params["mode"]?.jsonPrimitive?.contentOrNull?.lowercase()) {
                "text" -> ExtractMode.TEXT
                "links" -> ExtractMode.LINKS
                "metadata" -> ExtractMode.METADATA
                else -> ExtractMode.ARTICLE
            }

            val request = Request.Builder()
                .url(target)
                .tag(PrivateSearXNGRequest::class.java, PrivateSearXNGRequest)
                .header("User-Agent", ScrapeSchema.DEFAULT_USER_AGENT)
                .get()
                .build()

            val guarded = httpClient.searXngSearchClient(request).withEgressGuard()
            guarded.newCall(request).execute().use { resp ->
                require(resp.isSuccessful) { "HTTP ${resp.code}" }
                val html = boundedBody(resp, SCRAPE_BODY_CAP)
                val page = WebExtractor.extract(
                    html = html,
                    baseUrl = url,
                    mode = mode,
                    maxChars = 32 * 1024,
                    startIndex = 0,
                )
                require(page.text.isNotBlank() || mode != ExtractMode.ARTICLE) {
                    "no readable content extracted"
                }
                Result.success(ScrapedResult(
                    urls = listOf(
                        ScrapedResultUrl(
                            url = url,
                            content = page.text,
                            metadata = ScrapedResultMetadata(
                                title = page.title,
                                description = page.description,
                                language = page.language,
                            ),
                        ),
                    ),
                ))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) {
            Result.failure(IOException("SearXNG could not read the page"))
        } catch (e: IOException) {
            // Keep the existing blocked-target signal, without the destination from the DNS exception.
            Result.failure(IOException(if (e.message?.startsWith("blocked_private_address:") == true)
                "blocked_private_address" else "Unable to complete the SearXNG scrape"))
        } catch (_: Exception) {
            Result.failure(IOException("Unable to complete the SearXNG scrape"))
        }
    }


    @Serializable
    data class SearXNGResponse(
        @SerialName("results")
        val results: List<SearXNGResult>,
    )

    @Serializable
    data class SearXNGResult(
        @SerialName("url")
        val url: String,
        @SerialName("title")
        val title: String,
        @SerialName("content")
        val content: String,
    )
}
