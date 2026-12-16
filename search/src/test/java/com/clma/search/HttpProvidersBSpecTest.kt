package com.clma.search

import com.clma.ai.core.InputSchema
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Behaviour spec for the providers rewritten in chunk 9b. */
class HttpProvidersBSpecTest {
    private val common = SearchCommonOptions(resultSize = 3)
    private val q = buildJsonObject { put("query", "kotlin") }
    private val u = buildJsonObject { put("url", "https://example.com/a") }

    @Test
    fun doubaoModesUseTheirOwnEndpointAndBody() = FakeSearchHttp {
        if (it.url.encodedPath.endsWith("global_search")) {
            Canned(body = """{"Result":{"Documents":[]}}""")
        } else {
            Canned(body = """{"Result":{"WebResults":[{"Title":"T","Url":"https://t","Snippet":"sn","Summary":" "}]}}""")
        }
    }.exercise {
        val global = SearchServiceOptions.DoubaoOptions(apiKey = "dk", mode = DoubaoSearchMode.GLOBAL)
        DoubaoSearchService.search(q, SearchCommonOptions(resultSize = 99), global).getOrThrow()
        assertEquals("https://open.feedcoopapi.com/search_api/global_search", last.url.toString())
        assertEquals("""{"Query":"kotlin","DocCount":20,"MaxSnippetLength":300,"MaxImageCountPerDoc":1}""", last.bodyText())
        assertEquals("Bearer dk", last.header("Authorization"))
        val res = DoubaoSearchService.search(q, SearchCommonOptions(resultSize = 0), SearchServiceOptions.DoubaoOptions(apiKey = "dk")).getOrThrow()
        assertEquals("https://open.feedcoopapi.com/search_api/web_search", last.url.toString())
        assertEquals("""{"Query":"kotlin","SearchType":"web","Count":1,"QueryControl":{"QueryRewrite":false}}""", last.bodyText())
        assertEquals("sn", res.items.single().text)
    }

    @Test
    fun doubaoErrors() {
        fun fail(mode: DoubaoSearchMode, body: String) =
            runCatching { DoubaoSearchService.parseResponse(mode, body) }.exceptionOrNull()?.message
        assertEquals("bad key", fail(DoubaoSearchMode.CUSTOM, """{"ResponseMetadata":{"Error":{"Code":"401","Message":"bad key"}}}"""))
        assertEquals("401", fail(DoubaoSearchMode.GLOBAL, """{"ResponseMetadata":{"Error":{"Code":"401"}}}"""))
        assertEquals("Doubao response does not contain Result", fail(DoubaoSearchMode.CUSTOM, "{}"))
        assertEquals("Doubao API error #7", fail(DoubaoSearchMode.GLOBAL, """{"Result":{"ErrorCode":7}}"""))
        assertEquals("quota", fail(DoubaoSearchMode.GLOBAL, """{"Result":{"ErrorCode":7,"ErrorMsg":"quota"}}"""))
        FakeSearchHttp { Canned(code = 403, body = "denied") }.exercise {
            val r = DoubaoSearchService.search(q, common, SearchServiceOptions.DoubaoOptions())
            assertEquals("Doubao search failed #403: denied", r.exceptionOrNull()?.message)
        }
    }

    @Test
    fun zhipuRequestAndDecodeFailure() {
        val bodies = ArrayDeque(listOf("""{"search_result":[{"title":"T","link":"https://l","content":"C","icon":null}]}""", "{}"))
        FakeSearchHttp { Canned(body = bodies.removeFirst()) }.exercise {
            val opts = SearchServiceOptions.ZhipuOptions(apiKey = "zk")
            val res = ZhipuSearchService.search(q, common, opts).getOrThrow()
            assertEquals("https://open.bigmodel.cn/api/paas/v4/web_search", last.url.toString())
            assertEquals("""{"search_query":"kotlin","search_engine":"search_std","count":3}""", last.bodyText())
            assertEquals("Bearer zk", last.header("Authorization"))
            assertEquals("https://l", res.items.single().url)
            assertEquals("Failed to decode response: {}", ZhipuSearchService.search(q, common, opts).exceptionOrNull()?.message)
        }
    }

    @Test
    fun metasoRequestAndError() {
        val replies = ArrayDeque(listOf(Canned(body = """{"credits":1,"webpages":[{"title":"T","link":"https://m","score":"high","position":1,"date":"d"}]}"""), Canned(code = 402, body = "pay")))
        FakeSearchHttp { replies.removeFirst() }.exercise {
            val opts = SearchServiceOptions.MetasoOptions(apiKey = "mk")
            val res = MetasoSearchService.search(q, common, opts).getOrThrow()
            assertEquals("https://metaso.cn/api/v1/search", last.url.toString())
            assertEquals("""{"q":"kotlin","scope":"webpage","size":3,"includeSummary":false}""", last.bodyText())
            assertEquals("application/json", last.header("Accept"))
            assertEquals("", res.items.single().text)
            assertEquals("Search request failed with code 402: pay", MetasoSearchService.search(q, common, opts).exceptionOrNull()?.message)
        }
    }

    @Test
    fun ollamaClampsResultCountAndFetches() = FakeSearchHttp {
        if (it.url.encodedPath.endsWith("web_search")) Canned(body = """{"results":[{"title":"T","url":"https://o","content":"C"}]}""")
        else Canned(body = """{"title":"Page","content":"text","links":[]}""")
    }.exercise {
        val opts = SearchServiceOptions.OllamaOptions(apiKey = "ok")
        OllamaSearchService.search(q, SearchCommonOptions(resultSize = 1), opts).getOrThrow()
        assertEquals("""{"query":"kotlin","max_results":5}""", last.bodyText())
        OllamaSearchService.search(q, SearchCommonOptions(resultSize = 50), opts).getOrThrow()
        assertEquals("""{"query":"kotlin","max_results":10}""", last.bodyText())
        val page = OllamaSearchService.scrape(u, common, opts).getOrThrow().urls.single()
        assertEquals("https://ollama.com/api/web_fetch", last.url.toString())
        assertEquals("https://example.com/a", page.url)
        assertEquals("Page", page.metadata?.title)
    }

    @Test
    fun perplexityBudgetsAndFiltering() = FakeSearchHttp {
        Canned(body = """{"answer":"A","results":[{"title":"","url":"https://x"},{"title":"T1","url":"https://1","text":"t"},{"title":"T2","url":"https://2","snippet":"s"},{"title":"T3","url":"https://3"},{"title":"T4","url":"https://4"}]}""")
    }.exercise {
        assertEquals(
            "Perplexity API key is required",
            PerplexitySearchService.search(q, common, SearchServiceOptions.PerplexityOptions()).exceptionOrNull()?.message,
        )
        val res = PerplexitySearchService.search(q, common, SearchServiceOptions.PerplexityOptions(apiKey = "pk", maxTokens = 0, maxTokensPerPage = 512)).getOrThrow()
        assertEquals("""{"query":"kotlin","max_results":3,"max_tokens_per_page":512}""", last.bodyText())
        assertEquals(listOf("T1", "T2", "T3"), res.items.map { it.title })
        assertEquals(listOf("t", "s", ""), res.items.map { it.text })
        assertEquals("A", res.answer)
    }

    @Test
    fun grokCitationsBecomeItems() = FakeSearchHttp {
        Canned(body = """{"output":[{"type":"web_search_call"},{"type":"message","role":"assistant","content":[{"type":"output_text","text":"Answer","annotations":[{"type":"url_citation","url":"https://a"},{"type":"url_citation","url":"https://a"},{"type":"other","url":"https://z"},{"type":"url_citation","url":""},{"type":"url_citation","url":"https://b"}]}]}]}""")
    }.exercise {
        assertEquals("Grok API key is required", GrokSearchService.search(q, common, SearchServiceOptions.GrokOptions()).exceptionOrNull()?.message)
        val opts = SearchServiceOptions.GrokOptions(apiKey = "gk", model = "m", customUrl = "https://grok.local/v1/responses", systemPrompt = "sys")
        val res = GrokSearchService.search(q, common, opts).getOrThrow()
        assertEquals("https://grok.local/v1/responses", last.url.toString())
        assertEquals(
            """{"model":"m","input":[{"role":"system","content":"sys"},{"role":"user","content":"kotlin"}],"tools":[{"type":"web_search"},{"type":"x_search"}],"store":false}""",
            last.bodyText(),
        )
        assertEquals("Answer", res.answer)
        assertEquals(listOf("https://a", "https://b"), res.items.map { it.url })
        assertEquals("https://a", res.items.first().title)
        val schema = GrokSearchService.parameters(opts) as InputSchema.Obj
        assertTrue(schema.properties.toString().contains("natural language question"))
    }

    @Test
    fun tinyfishSearchAndFetch() = FakeSearchHttp {
        if (it.method == "GET") Canned(body = """{"results":[{"title":"T","url":"https://t"}]}""")
        else Canned(body = """{"results":[{"url":"https://example.com/a","title":"P","language":"en"}]}""")
    }.exercise {
        val opts = SearchServiceOptions.TinyfishOptions(apiKey = "tk")
        val res = TinyfishSearchService.search(buildJsonObject { put("query", "a&b") }, common, opts).getOrThrow()
        assertEquals("a&b", last.url.queryParameter("query"))
        assertEquals("tk", last.header("X-API-Key"))
        assertEquals("", res.items.single().text)
        val page = TinyfishSearchService.scrape(u, common, opts).getOrThrow().urls.single()
        assertEquals("""{"urls":["https://example.com/a"],"format":"markdown"}""", last.bodyText())
        assertEquals("", page.content)
        assertEquals("en", page.metadata?.language)
    }

    @Test
    fun bingResultBlocksAreMapped() {
        val html = """
            <ol><li class="b_algo"><h2><a href="https://one">One <b>bold</b></a></h2><div class="b_caption"><p>First caption</p></div></li>
            <li class="b_algo"><h2><a href="https://two">Two</a></h2></li>
            <li class="other"><h2><a href="https://ad">Ad</a></h2></li></ol>
        """.trimIndent()
        val items = BingSearchService.resultItems(Jsoup.parse(html))
        assertEquals(listOf("One bold", "Two"), items.map { it.title })
        assertEquals(listOf("https://one", "https://two"), items.map { it.url })
        assertEquals(listOf("First caption", ""), items.map { it.text })
    }

    @Test
    fun customJsSchemaAndQuoting() {
        assertNull(CustomJsSearchService.scrapingParameters(SearchServiceOptions.CustomJsOptions()))
        val schema = CustomJsSearchService.scrapingParameters(SearchServiceOptions.CustomJsOptions(scrapeScript = "function scrape(u){}")) as InputSchema.Obj
        assertEquals("""{"urls":{"type":"array","description":"urls to scrape","items":{"type":"string"}}}""", schema.properties.toString())
        assertEquals(listOf("urls"), schema.required)
        assertEquals("\"a\\\"b\\\\c\\nd\\te\\rf\"", CustomJsSearchService.jsStringLiteral("a\"b\\c\nd\te\rf"))
        assertEquals(
            "Search script is empty",
            kotlinx.coroutines.runBlocking {
                CustomJsSearchService.search(q, common, SearchServiceOptions.CustomJsOptions(searchScript = " "))
            }.exceptionOrNull()?.message,
        )
    }
}
