package com.clma.search

import android.content.Context
import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import com.clma.ai.util.KeyRoulette
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlin.reflect.KClass

/**
 * A web search provider. [T] is its persisted settings type. [search] answers the model's search
 * tool; [scrape] (when [scrapingParameters] is non-null) answers the page-reading tool. Both
 * return failures as [Result.failure] rather than throwing.
 */
interface SearchService<T : SearchServiceOptions> {
    val name: String

    fun parameters(options: T): InputSchema?

    fun scrapingParameters(options: T): InputSchema?

    @Composable
    fun Description()

    suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: T
    ): Result<SearchResult>

    suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: T
    ): Result<ScrapedResult>

    companion object {
        /** The provider implementation for a settings entry. */
        @Suppress("UNCHECKED_CAST")
        fun <T : SearchServiceOptions> getService(options: T): SearchService<T> {
            val service: SearchService<*> = when (options) {
                is SearchServiceOptions.DuckDuckGoOptions -> DuckDuckGoSearchService
                is SearchServiceOptions.BingLocalOptions -> BingSearchService
                is SearchServiceOptions.SearXNGOptions -> SearXNGService
                is SearchServiceOptions.CustomJsOptions -> CustomJsSearchService
                is SearchServiceOptions.TavilyOptions -> TavilySearchService
                is SearchServiceOptions.ExaOptions -> ExaSearchService
                is SearchServiceOptions.FirecrawlOptions -> FirecrawlSearchService
                is SearchServiceOptions.JinaOptions -> JinaSearchService
                is SearchServiceOptions.BraveOptions -> BraveSearchService
                is SearchServiceOptions.SerperOptions -> SerperSearchService
                is SearchServiceOptions.LinkUpOptions -> LinkUpService
                is SearchServiceOptions.BochaOptions -> BochaSearchService
                is SearchServiceOptions.ZhipuOptions -> ZhipuSearchService
                is SearchServiceOptions.DoubaoOptions -> DoubaoSearchService
                is SearchServiceOptions.MetasoOptions -> MetasoSearchService
                is SearchServiceOptions.OllamaOptions -> OllamaSearchService
                is SearchServiceOptions.PerplexityOptions -> PerplexitySearchService
                is SearchServiceOptions.GrokOptions -> GrokSearchService
                is SearchServiceOptions.TinyfishOptions -> TinyfishSearchService
            }
            return service as SearchService<T>
        }

        /** Shared client for every provider; replaced by the app's client in [init]. */
        @Volatile
        internal var httpClient: OkHttpClient = OkHttpClient.Builder()
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()

        /** Picks among several comma/space separated API keys. */
        @Volatile
        internal var keyRoulette: KeyRoulette = KeyRoulette.default()

        /** Installs the app's HTTP client; with a [context], key rotation remembers recent use. */
        fun init(client: OkHttpClient, context: Context? = null) {
            httpClient = client
            keyRoulette = context?.let { KeyRoulette.lru(it) } ?: KeyRoulette.default()
        }

        /** Lenient reader for provider responses. */
        internal val json: Json by lazy {
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }
        }
    }
}

/** Labels and default factories of every provider type, in the order the picker shows them. */
internal object ProviderCatalog {
    private class Entry(
        val type: KClass<out SearchServiceOptions>,
        val label: String,
        val blank: () -> SearchServiceOptions,
    )

    private val entries = listOf(
        Entry(SearchServiceOptions.BingLocalOptions::class, "Bing") { SearchServiceOptions.BingLocalOptions() },
        Entry(SearchServiceOptions.DuckDuckGoOptions::class, "Built-in") { SearchServiceOptions.DuckDuckGoOptions() },
        Entry(SearchServiceOptions.ZhipuOptions::class, "智谱") { SearchServiceOptions.ZhipuOptions() },
        Entry(SearchServiceOptions.DoubaoOptions::class, "豆包") { SearchServiceOptions.DoubaoOptions() },
        Entry(SearchServiceOptions.TavilyOptions::class, "Tavily") { SearchServiceOptions.TavilyOptions() },
        Entry(SearchServiceOptions.ExaOptions::class, "Exa") { SearchServiceOptions.ExaOptions() },
        Entry(SearchServiceOptions.SearXNGOptions::class, "SearXNG") { SearchServiceOptions.SearXNGOptions() },
        Entry(SearchServiceOptions.LinkUpOptions::class, "LinkUp") { SearchServiceOptions.LinkUpOptions() },
        Entry(SearchServiceOptions.BraveOptions::class, "Brave") { SearchServiceOptions.BraveOptions() },
        Entry(SearchServiceOptions.MetasoOptions::class, "秘塔") { SearchServiceOptions.MetasoOptions() },
        Entry(SearchServiceOptions.OllamaOptions::class, "Ollama") { SearchServiceOptions.OllamaOptions() },
        Entry(SearchServiceOptions.PerplexityOptions::class, "Perplexity") { SearchServiceOptions.PerplexityOptions() },
        Entry(SearchServiceOptions.FirecrawlOptions::class, "Firecrawl") { SearchServiceOptions.FirecrawlOptions() },
        Entry(SearchServiceOptions.JinaOptions::class, "Jina") { SearchServiceOptions.JinaOptions() },
        Entry(SearchServiceOptions.BochaOptions::class, "博查") { SearchServiceOptions.BochaOptions() },
        Entry(SearchServiceOptions.GrokOptions::class, "Grok") { SearchServiceOptions.GrokOptions() },
        Entry(SearchServiceOptions.TinyfishOptions::class, "Tinyfish") { SearchServiceOptions.TinyfishOptions() },
        Entry(SearchServiceOptions.SerperOptions::class, "Serper") { SearchServiceOptions.SerperOptions() },
        Entry(SearchServiceOptions.CustomJsOptions::class, "Custom JS") { SearchServiceOptions.CustomJsOptions() },
    )

    val labels: Map<KClass<out SearchServiceOptions>, String> = entries.associate { it.type to it.label }

    fun blank(type: KClass<out SearchServiceOptions>): SearchServiceOptions =
        entries.firstOrNull { it.type == type }?.blank?.invoke()
            ?: error("Unsupported search service type: ${type.qualifiedName}")
}

/** Upper bound for a scraped page body, applied before HTML parsing to bound memory. */
internal const val SCRAPE_BODY_CAP = 256 * 1024

/**
 * Reads at most [capBytes] bytes of [response]'s body and decodes them with the declared charset
 * (UTF-8 when none). Never buffers more than the cap, however large the body is.
 */
internal fun boundedBody(response: Response, capBytes: Int): String {
    val charset = response.body.contentType()?.charset() ?: Charsets.UTF_8
    val source = response.body.source()
    val sink = Buffer()
    val limit = capBytes.toLong()
    while (sink.size < limit) {
        if (source.read(sink, limit - sink.size) == -1L) break
    }
    return sink.readString(charset)
}

/** Suspends until [this] call answers; the response is closed if the caller was cancelled meanwhile. */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            cont.resume(response) { _, value, _ -> runCatching { value.close() } }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    })
}
