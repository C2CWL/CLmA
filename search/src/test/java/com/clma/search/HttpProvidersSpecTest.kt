package com.clma.search

import com.clma.ai.core.InputSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Behaviour spec for the HTTP providers rewritten in chunk 9a. */
class HttpProvidersSpecTest {
    private val common = SearchCommonOptions(resultSize = 3)
    private val q = buildJsonObject { put("query", "kotlin") }
    private val u = buildJsonObject { put("url", "https://example.com/a") }

    private val linkUpSources = (1..5).joinToString(",", prefix = "{\"answer\":\"A\",\"sources\":[", postfix = "]}") { i ->
        "{\"name\":\"n$i\",\"url\":\"https://$i\",\"snippet\":\"s$i\"}"
    }

    private fun props(schema: InputSchema?): JsonObject = (schema as InputSchema.Obj).properties

    @Test
    fun querySchemasAreTheSharedShape() {
        val expected = """{"query":{"type":"string","description":"search keyword"}}"""
        listOf(
            BraveSearchService.parameters(SearchServiceOptions.BraveOptions()),
            SerperSearchService.parameters(SearchServiceOptions.SerperOptions()),
            LinkUpService.parameters(SearchServiceOptions.LinkUpOptions()),
            JinaSearchService.parameters(SearchServiceOptions.JinaOptions()),
            BochaSearchService.parameters(SearchServiceOptions.BochaOptions()),
        ).forEach {
            assertEquals(expected, props(it).toString())
            assertEquals(listOf("query"), (it as InputSchema.Obj).required)
        }
        val tavily = props(TavilySearchService.parameters(SearchServiceOptions.TavilyOptions()))
        assertEquals("""["general","news","finance"]""", tavily["topic"]!!.jsonObject["enum"].toString())
        assertEquals(
            """{"url":{"type":"string","description":"URL to scrape"},"onlyMainContent":{"type":"boolean","description":"Whether to only scrape main content, default is true"}}""",
            props(FirecrawlSearchService.scrapingParameters(SearchServiceOptions.FirecrawlOptions())).toString(),
        )
        assertNull(BraveSearchService.scrapingParameters(SearchServiceOptions.BraveOptions()))
    }

    @Test
    fun tavilySearchAndExtract() = FakeSearchHttp {
        if (it.url.encodedPath == "/search") {
            Canned(body = """{"query":"kotlin","answer":"A","images":["https://i/1"],"results":[{"title":"T","url":"https://t","content":"C","score":0.5}]}""")
        } else {
            Canned(body = """{"results":[{"url":"https://example.com/a","raw_content":"RAW"}]}""")
        }
    }.exercise {
        val opts = SearchServiceOptions.TavilyOptions(apiKey = "k1", depth = "")
        val result = TavilySearchService.search(buildJsonObject { put("query", "kotlin"); put("topic", "news") }, common, opts).getOrThrow()
        assertEquals("https://api.tavily.com/search", last.url.toString())
        assertEquals("Bearer k1", last.header("Authorization"))
        assertEquals(
            """{"query":"kotlin","max_results":3,"search_depth":"advanced","topic":"news","include_answer":"advanced","include_images":true}""",
            last.bodyText(),
        )
        assertEquals("A", result.answer)
        assertEquals(listOf("https://i/1"), result.images)
        assertEquals("C", result.items.single().text)
        val scraped = TavilySearchService.scrape(u, common, opts).getOrThrow()
        assertEquals("""{"urls":["https://example.com/a"]}""", last.bodyText())
        assertEquals("RAW", scraped.urls.single().content)
        val bad = TavilySearchService.search(buildJsonObject { put("query", "x"); put("topic", "sports") }, common, opts)
        assertEquals("topic must be one of `general`, `news`, `finance`", bad.exceptionOrNull()?.message)
    }

    @Test
    fun tavilyHttpErrorMessage() = FakeSearchHttp { Canned(code = 500) }.exercise {
        val r = TavilySearchService.search(q, common, SearchServiceOptions.TavilyOptions(apiKey = "k"))
        assertEquals("response failed #500", r.exceptionOrNull()?.message)
    }

    @Test
    fun braveSearchUsesQueryStringAndRawKey() = FakeSearchHttp {
        Canned(body = """{"web":{"results":[{"type":"r","title":"T","url":"https://t"},{"title":"U","url":"https://u","description":"D"}]}}""")
    }.exercise {
        val result = BraveSearchService.search(buildJsonObject { put("query", "a b") }, common, SearchServiceOptions.BraveOptions(apiKey = "k1,k2")).getOrThrow()
        assertEquals("GET", last.method)
        assertEquals("a b", last.url.queryParameter("q"))
        assertEquals("3", last.url.queryParameter("count"))
        assertEquals("k1,k2", last.header("X-Subscription-Token"))
        assertEquals(listOf("", "D"), result.items.map { it.text })
        assertNull(result.answer)
        assertEquals(
            "Scraping is not supported for Brave",
            BraveSearchService.scrape(u, common, SearchServiceOptions.BraveOptions()).exceptionOrNull()?.message,
        )
    }

    @Test
    fun braveErrorIncludesStatusMessage() = FakeSearchHttp { Canned(code = 429, message = "Too Many") }.exercise {
        val r = BraveSearchService.search(q, common, SearchServiceOptions.BraveOptions())
        assertEquals("Brave search failed with code 429: Too Many", r.exceptionOrNull()?.message)
    }

    @Test
    fun serperAnswerFallbacks() {
        val bodies = ArrayDeque(
            listOf(
                """{"answerBox":{"snippet":"S"},"knowledgeGraph":{"description":"K"},"organic":[{"title":"T","link":"https://l"}]}""",
                """{"knowledgeGraph":{"description":"K"}}""",
                """{}""",
            )
        )
        FakeSearchHttp { Canned(body = bodies.removeFirst()) }.exercise {
            val opts = SearchServiceOptions.SerperOptions(apiKey = "sk")
            val first = SerperSearchService.search(q, common, opts).getOrThrow()
            assertEquals("https://google.serper.dev/search", last.url.toString())
            assertEquals("sk", last.header("X-API-KEY"))
            assertEquals("application/json", last.header("Content-Type"))
            assertEquals("""{"q":"kotlin","num":3}""", last.bodyText())
            assertEquals("S", first.answer)
            assertEquals("https://l", first.items.single().url)
            assertEquals("", first.items.single().text)
            assertEquals("K", SerperSearchService.search(q, common, opts).getOrThrow().answer)
            val empty = SerperSearchService.search(q, common, opts).getOrThrow()
            assertNull(empty.answer)
            assertTrue(empty.items.isEmpty())
        }
    }

    @Test
    fun linkUpSearchTrimsToResultSizeAndFetchesMarkdown() = FakeSearchHttp {
        if (it.url.encodedPath.endsWith("/search")) {
            Canned(body = linkUpSources)
        } else {
            Canned(body = """{"markdown":"# md"}""")
        }
    }.exercise {
        val opts = SearchServiceOptions.LinkUpOptions(apiKey = "lk")
        val res = LinkUpService.search(q, common, opts).getOrThrow()
        assertEquals("""{"q":"kotlin","depth":"standard","outputType":"sourcedAnswer","includeImages":"false"}""", last.bodyText())
        assertEquals("Bearer lk", last.header("Authorization"))
        assertEquals(listOf("n1", "n2", "n3"), res.items.map { it.title })
        assertEquals("A", res.answer)
        val page = LinkUpService.scrape(u, common, opts).getOrThrow().urls.single()
        assertEquals("https://api.linkup.so/v1/fetch", last.url.toString())
        assertEquals("""{"url":"https://example.com/a","includeRawHtml":false,"renderJs":false,"extractImages":false}""", last.bodyText())
        assertEquals("https://example.com/a", page.url)
        assertEquals("# md", page.content)
    }

    @Test
    fun linkUpErrorCarriesBody() = FakeSearchHttp { Canned(code = 400, body = "nope") }.exercise {
        assertEquals(
            "response failed #400: nope",
            LinkUpService.search(q, common, SearchServiceOptions.LinkUpOptions()).exceptionOrNull()?.message,
        )
    }

    @Test
    fun jinaUsesConfiguredOrDefaultEndpoints() = FakeSearchHttp {
        if (it.header("X-Return-Format") == null) {
            Canned(body = """{"code":200,"status":20000,"data":[{"title":"a","url":"https://a","description":"d1"},{"title":"b","url":"https://b","description":"d2"},{"title":"c","url":"https://c","description":"d3"},{"title":"d","url":"https://d","description":"d4"}]}""")
        } else {
            Canned(body = """{"code":200,"status":20000,"data":{"title":"T","url":"https://final","content":"body"}}""")
        }
    }.exercise {
        val opts = SearchServiceOptions.JinaOptions(apiKey = "jk", searchUrl = " ", scrapeUrl = "https://reader.local/")
        val res = JinaSearchService.search(q, common, opts).getOrThrow()
        assertEquals("https://s.jina.ai/", last.url.toString())
        assertEquals("Bearer jk", last.header("Authorization"))
        assertEquals("application/json", last.header("Accept"))
        assertEquals("""{"q":"kotlin"}""", last.bodyText())
        assertEquals(3, res.items.size)
        val page = JinaSearchService.scrape(u, common, opts).getOrThrow().urls.single()
        assertEquals("https://reader.local/", last.url.toString())
        assertEquals("markdown", last.header("X-Return-Format"))
        assertEquals("https://final", page.url)
        assertEquals("T", page.metadata?.title)
        assertEquals("", page.metadata?.description)
    }

    @Test
    fun jinaScrapeErrorMentionsUrl() = FakeSearchHttp { Canned(code = 404) }.exercise {
        assertEquals(
            "response failed for url https://example.com/a #404",
            JinaSearchService.scrape(u, common, SearchServiceOptions.JinaOptions()).exceptionOrNull()?.message,
        )
    }

    @Test
    fun bochaEnvelopeHandling() {
        val bodies = ArrayDeque(
            listOf(
                """{"code":200,"data":{"webPages":{"value":[{"name":"N","url":"https://n","snippet":"sn","summary":"su"},{"name":"M","url":"https://m","snippet":"sn2"}]}}}""",
                """{"code":403,"msg":"denied"}""",
                """not json""",
            )
        )
        FakeSearchHttp { Canned(body = bodies.removeFirst()) }.exercise {
            val opts = SearchServiceOptions.BochaOptions(apiKey = "bk", summary = false)
            val ok = BochaSearchService.search(q, common, opts).getOrThrow()
            assertEquals("""{"query":"kotlin","summary":false,"count":3}""", last.bodyText())
            assertEquals("Bearer bk", last.header("Authorization"))
            assertTrue(last.body!!.contentType().toString().startsWith("application/json"))
            assertEquals(listOf("su", "sn2"), ok.items.map { it.text })
            assertEquals("Bocha API error: denied", BochaSearchService.search(q, common, opts).exceptionOrNull()?.message)
            assertEquals("Failed to decode response: not json", BochaSearchService.search(q, common, opts).exceptionOrNull()?.message)
        }
    }

    @Test
    fun firecrawlSearchListsAndOptionalKey() = FakeSearchHttp {
        Canned(body = """{"success":true,"data":{"web":[{"url":"https://w","title":"W","description":"wd"}],"news":[{"title":"N","url":"https://n","snippet":"ns","date":"today"}]}}""")
    }.exercise {
        val args = buildJsonObject {
            put("query", "kotlin")
            put("sources", "web, news ,")
            put("categories", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(" ")) })
        }
        val res = FirecrawlSearchService.search(args, common, SearchServiceOptions.FirecrawlOptions()).getOrThrow()
        assertNull(last.header("Authorization"))
        assertEquals("""{"query":"kotlin","limit":3,"sources":["web","news"]}""", last.bodyText())
        assertEquals(listOf("wd", "ns\ntoday"), res.items.map { it.text })
        FirecrawlSearchService.search(q, common, SearchServiceOptions.FirecrawlOptions(apiKey = "fk"))
        assertEquals("Bearer fk", last.header("Authorization"))
    }

    @Test
    fun firecrawlScrape() {
        val bodies = ArrayDeque(
            listOf(
                """{"success":true,"data":{"markdown":"# hi"}}""",
                """{"success":false}""",
                """{"success":true}""",
            )
        )
        FakeSearchHttp { Canned(body = bodies.removeFirst()) }.exercise {
            val opts = SearchServiceOptions.FirecrawlOptions()
            val args = buildJsonObject { put("url", "https://example.com/a"); put("onlyMainContent", "false") }
            val page = FirecrawlSearchService.scrape(args, common, opts).getOrThrow().urls.single()
            assertEquals(
                """{"url":"https://example.com/a","onlyMainContent":false,"maxAge":172800000,"parsers":[],"formats":["markdown"]}""",
                last.bodyText(),
            )
            assertEquals("# hi", page.content)
            assertEquals("scrape request failed", FirecrawlSearchService.scrape(u, common, opts).exceptionOrNull()?.message)
            assertEquals("empty response data", FirecrawlSearchService.scrape(u, common, opts).exceptionOrNull()?.message)
        }
    }

    @Test
    fun exaSearchAndContentsOverHttp() = FakeSearchHttp {
        Canned(body = """{"results":[{"id":"1","title":"T","url":"https://t","text":"body","image":" ","publishedDate":"2026-01-01"}],"output":{"content":"ans"}}""")
    }.exercise {
        val opts = SearchServiceOptions.ExaOptions(apiKey = "ek")
        val res = ExaSearchService.search(q, SearchCommonOptions(resultSize = 2, snippetMaxChars = 0), opts).getOrThrow()
        assertEquals("https://api.exa.ai/search", last.url.toString())
        assertEquals("Bearer ek", last.header("Authorization"))
        assertEquals("""{"query":"kotlin","numResults":2,"type":"auto","contents":{"text":true}}""", last.bodyText())
        assertEquals("ans", res.answer)
        assertTrue(res.images.isEmpty())
        val scraped = ExaSearchService.scrape(u, SearchCommonOptions(scrapeMaxChars = 0), opts).getOrThrow().urls.single()
        assertEquals("https://api.exa.ai/contents", last.url.toString())
        assertEquals("""{"urls":["https://example.com/a"],"text":{"maxCharacters":8000}}""", last.bodyText())
        assertEquals("2026-01-01", scraped.metadata?.publishedDate)
        assertEquals("T", scraped.metadata?.title)
    }

    @Test
    fun exaEvidenceBodyOrder() {
        val body = ExaSearchService.buildSearchRequestBody(
            buildJsonObject {
                put("query", "q")
                put("type", "deep")
                put("excludeDomains", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("b.com")) })
                put("startPublishedDate", "2026-01-01")
                put("maxAgeHours", -1)
            },
            resultSize = 5,
            snippetMaxChars = 20_000,
        )
        assertEquals(
            """{"query":"q","numResults":5,"type":"deep","startPublishedDate":"2026-01-01","excludeDomains":["b.com"],"contents":{"text":{"maxCharacters":10000},"highlights":{"maxCharacters":1200},"maxAgeHours":-1}}""",
            body.toString(),
        )
        assertEquals("b.com", body["excludeDomains"]!!.jsonArray.single().jsonPrimitive.content)
    }

    @Test
    fun exaDecodeFailureEchoesBody() = FakeSearchHttp { Canned(body = "oops") }.exercise {
        val r = ExaSearchService.search(q, common, SearchServiceOptions.ExaOptions())
        assertEquals("Failed to decode response: oops", r.exceptionOrNull()?.message)
    }
}
