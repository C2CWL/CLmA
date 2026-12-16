package com.clma.search

import androidx.compose.runtime.Composable
import com.clma.ai.core.InputSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType

/** Zhipu (BigModel) web search, standard engine. Search only. */
object ZhipuSearchService : SearchService<SearchServiceOptions.ZhipuOptions> {
    override val name: String = "Zhipu"

    @Composable
    override fun Description() = ApiKeyLink("https://bigmodel.cn/usercenter/proj-mgmt/apikeys")

    override fun parameters(options: SearchServiceOptions.ZhipuOptions): InputSchema? = querySchema()

    override fun scrapingParameters(options: SearchServiceOptions.ZhipuOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.ZhipuOptions,
    ): Result<SearchResult> = providerCall {
        val payload = buildJsonObject {
            put("search_query", params.requiredTextArg("query"))
            put("search_engine", "search_std")
            put("count", commonOptions.resultSize)
        }
        val reply = send(
            jsonPost(
                url = "https://open.bigmodel.cn/api/paas/v4/web_search",
                payload = payload,
                headers = mapOf("Authorization" to "Bearer ${serviceOptions.apiKey}"),
                mediaType = "application/json".toMediaType(),
            )
        )
        check(reply.ok) { "response failed #${reply.code}" }
        val hits = try {
            reply.decoded<Answer>().hits
        } catch (e: Exception) {
            error("Failed to decode response: ${reply.body}")
        }
        SearchResult(items = hits.map { SearchResult.SearchResultItem(title = it.title, url = it.link, text = it.content) })
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.ZhipuOptions,
    ): Result<ScrapedResult> = scrapeUnsupported("Zhipu")

    @Serializable
    private class Answer(@SerialName("search_result") val hits: List<Hit>)

    @Serializable
    private class Hit(val title: String, val link: String, val content: String)
}
