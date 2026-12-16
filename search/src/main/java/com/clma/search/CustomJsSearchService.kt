package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.common.js.injectFetch
import com.whl.quickjs.wrapper.QuickJSContext

/**
 * User-scripted provider. The search script must define `search(query, resultSize)`; the optional
 * scrape script defines `scrape(urls)`. Both run in a fresh QuickJS context with a `fetch`
 * bridge, and must return objects shaped like [SearchResult] / [ScrapedResult].
 */
object CustomJsSearchService : SearchService<SearchServiceOptions.CustomJsOptions> {
    override val name: String = "Custom JS"

    @Composable
    override fun Description() {
        Text(stringResource(R.string.custom_js_desc))
    }

    override fun parameters(options: SearchServiceOptions.CustomJsOptions): InputSchema? = querySchema()

    /** Offered only when a scrape script is configured. */
    override fun scrapingParameters(options: SearchServiceOptions.CustomJsOptions): InputSchema? =
        if (options.scrapeScript.isBlank()) null
        else toolSchema { stringArray("urls", "urls to scrape", required = true) }

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.CustomJsOptions,
    ): Result<SearchResult> = providerCall {
        val query = params.requiredTextArg("query")
        val script = serviceOptions.searchScript.ifBlank { error("Search script is empty") }
        val output = runScript(script, "search(${jsStringLiteral(query)}, ${commonOptions.resultSize})")
        SearchService.json.decodeFromString<SearchResult>(output)
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.CustomJsOptions,
    ): Result<ScrapedResult> = providerCall {
        val script = serviceOptions.scrapeScript.ifBlank { error("Scrape script is empty") }
        val urls = params["urls"] ?: error("urls is required")
        val output = runScript(script, "scrape($urls)")
        SearchService.json.decodeFromString<ScrapedResult>(output)
    }

    /** Evaluates [script], then [call] wrapped in JSON.stringify; the context is always destroyed. */
    private fun runScript(script: String, call: String): String {
        val js = QuickJSContext.create()
        return try {
            js.injectFetch(SearchService.httpClient)
            js.evaluate(script)
            js.evaluate("JSON.stringify($call)") as? String ?: error("Function returned null or undefined")
        } finally {
            js.destroy()
        }
    }

    /** Double-quoted JS literal; escapes quote, backslash, CR, LF and tab. */
    internal fun jsStringLiteral(value: String): String = buildString(value.length + 2) {
        append('"')
        value.forEach { c ->
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
        append('"')
    }
}
