package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Asks a Grok model (xAI Responses API) with the web and X search tools enabled. The answer is
 * the assistant's output text; result items are its distinct URL citations.
 */
object GrokSearchService : SearchService<SearchServiceOptions.GrokOptions> {
    override val name: String = "Grok"

    @Composable
    override fun Description() = ApiKeyLink("https://console.x.ai/")

    override fun parameters(options: SearchServiceOptions.GrokOptions): InputSchema? =
        querySchema("The question to ask, can be a natural language question")

    override fun scrapingParameters(options: SearchServiceOptions.GrokOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.GrokOptions,
    ): Result<SearchResult> = providerCall {
        check(serviceOptions.apiKey.isNotBlank()) { "Grok API key is required" }
        val query = params.requiredTextArg("query")
        val payload = buildJsonObject {
            put("model", serviceOptions.model)
            put("input", JsonArray(listOf(message("system", serviceOptions.systemPrompt), message("user", query))))
            put("tools", buildJsonArray {
                add(buildJsonObject { put("type", "web_search") })
                add(buildJsonObject { put("type", "x_search") })
            })
            put("store", false)
        }
        val headers = mapOf(
            "Authorization" to "Bearer ${serviceOptions.apiKey}",
            "Content-Type" to "application/json",
        )
        val reply = send(jsonPost(serviceOptions.customUrl, payload, headers))
        check(reply.ok) { "response failed #${reply.code}: ${reply.body}" }
        val text = reply.decoded<Reply>().output
            .firstOrNull { it.type == "message" && it.role == "assistant" }
            ?.content
            ?.firstOrNull { it.type == "output_text" }
        val citations = text?.annotations.orEmpty()
            .filter { it.type == "url_citation" }
            .mapNotNull { it.url?.takeIf(String::isNotBlank) }
            .distinct()
            .take(commonOptions.resultSize)
        SearchResult(
            answer = text?.text,
            items = citations.map { SearchResult.SearchResultItem(title = it, url = it, text = "") },
        )
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.GrokOptions,
    ): Result<ScrapedResult> = scrapeUnsupported("Grok")

    private fun message(role: String, content: String) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    @Serializable
    private class Reply(val output: List<Output> = emptyList())

    @Serializable
    private class Output(val type: String, val role: String? = null, val content: List<Content>? = null)

    @Serializable
    private class Content(val type: String, val text: String? = null, val annotations: List<Citation>? = null)

    @Serializable
    private class Citation(val type: String, val url: String? = null)
}
