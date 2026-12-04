package com.clma.search

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class SearXNGAuthTest {
    private val publicProfile = SearchServiceOptions.SearXNGOptions(url = "http://search.example/subpath/")
    private val bearerProfile = publicProfile.copy(url = "https://search.example/subpath", authMode = SearXNGAuthMode.BEARER,
        bearerToken = "opaque.example-secret_42")
    private val query = "private query + 例 & filter"
    private val client = OkHttpClient()

    @Test
    fun legacyBasicAndPublicProfilesStillUseTheExpectedAuth() {
        val legacy = Json.decodeFromString<SearchServiceOptions.SearXNGOptions>(
            """{"url":"https://search.example","username":"legacy-user","password":"legacy-secret"}""")
        assertEquals(SearXNGAuthMode.BASIC, legacy.effectiveAuthMode)
        val basic = searXngSearchRequest(legacy, query)
        assertEquals(Credentials.basic("legacy-user", "legacy-secret"), basic.header("Authorization"))
        assertFalse(searXngSearchClient(basic).followRedirects)
        val request = searXngSearchRequest(publicProfile, query)
        assertNull(request.header("Authorization"))
        assertEquals("/subpath/search", request.url.encodedPath)
        assertEquals(query, request.url.queryParameter("q"))
        assertEquals("json", request.url.queryParameter("format"))
        assertTrue(searXngSearchClient(request).followRedirects)
    }

    @Test
    fun bearerIsHeaderOnlyAndAuthenticatedRedirectsAreNotFollowed() {
        val request = searXngSearchRequest(bearerProfile.copy(engines = "engine1,engine2", language = "zh-CN"), query)
        assertSame(PrivateSearXNGRequest, request.tag(PrivateSearXNGRequest::class.java))
        assertEquals("Bearer ${bearerProfile.bearerToken}", request.header("Authorization"))
        assertFalse(request.url.toString().contains(bearerProfile.bearerToken))
        assertEquals("engine1,engine2", request.url.queryParameter("engines"))
        assertEquals("zh-CN", request.url.queryParameter("language"))
        assertFalse(searXngSearchClient(request).followRedirects)
        assertFalse(searXngSearchClient(request).followSslRedirects)
        val none = searXngSearchRequest(bearerProfile.copy(authMode = SearXNGAuthMode.NONE), query)
        assertNull(none.header("Authorization"))
    }

    @Test
    fun rejectsPlaintextBadCredentialsAndCredentialsEmbeddedInURLs() {
        val rejected = listOf(
            bearerProfile.copy(url = publicProfile.url),
            publicProfile.copy(username = "u", password = "p"),
            bearerProfile.copy(bearerToken = "not\r\na-token"),
            bearerProfile.copy(bearerToken = ""),
            publicProfile.copy(url = "http://username:password@search.example"),
            publicProfile.copy(url = "https://search.example/?access_token=secret"),
            bearerProfile.copy(authMode = SearXNGAuthMode.BASIC, username = "u"),
        )
        rejected.forEach { options ->
            assertThrows(IllegalArgumentException::class.java) { searXngSearchRequest(options, query) }
        }
    }

    @Test
    fun editingTheOriginClearsCredentialsAndPrintingTheProfileDoesNotExposeThem() {
        val configured = bearerProfile.copy(username = "old-user", password = "legacy-secret")
        assertEquals(configured.bearerToken, configured.withSearchUrl("https://search.example:443/new").bearerToken)
        for (changed in listOf("https://other.example/new", "https://search.example:8443/new", "http://search.example/new")) {
            val revised = configured.withSearchUrl(changed)
            assertEquals(SearXNGAuthMode.BEARER, revised.effectiveAuthMode)
            assertEquals("", revised.bearerToken)
            assertEquals("", revised.username)
            assertEquals("", revised.password)
        }
        assertFalse(configured.toString().contains(configured.bearerToken))
        assertFalse(configured.toString().contains(configured.password))
        assertFalse(configured.toString().contains(configured.username))
    }

    @Test
    fun invalidResponsesAndTransportExceptionsCannotEchoPrivateData() = runBlocking {
        val args = buildJsonObject { put("query", query) }
        val original = SearchService.httpClient
        try {
            var status = 401
            var payload = """{"print":"private service response ${bearerProfile.bearerToken}"}"""
            var transportFailure = false
            var auth: String? = null
            var tagged = false
            SearchService.httpClient = client.newBuilder().addInterceptor { chain ->
                val request = chain.request()
                auth = request.header("Authorization")
                tagged = request.tag(PrivateSearXNGRequest::class.java) != null
                if (transportFailure) throw IOException("request URL ${request.url}, raw query $query")
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
                    .message("Result").body(payload.toResponseBody()).build()
            }.build()
            suspend fun search() = SearXNGService.search(args, SearchCommonOptions(), bearerProfile)
            assertEquals("SearXNG request failed with HTTP 401", search().exceptionOrNull()?.message)
            assertEquals("Bearer ${bearerProfile.bearerToken}", auth)
            assertTrue(tagged)
            status = 200
            assertEquals("SearXNG returned invalid search results", search().exceptionOrNull()?.message)
            payload = """{"results":[{"url":"https://example.org","title":"Result","content":"Summary"}]}"""
            assertTrue(search().isSuccess)
            transportFailure = true
            val failure = search().exceptionOrNull()
            assertEquals("Unable to complete the SearXNG request", failure?.message)
            assertNull(failure?.cause)
        } finally {
            SearchService.httpClient = original
        }
    }

    @Test
    fun scrapeNeverUsesTheConfiguredSearchCredentials() = runBlocking {
        val original = SearchService.httpClient
        try {
            var auth: String? = "unobserved"
            var host: String? = null
            var tagged = false
            SearchService.httpClient = client.newBuilder().addInterceptor { chain ->
                val request = chain.request()
                auth = request.header("Authorization")
                host = request.url.host
                tagged = request.tag(PrivateSearXNGRequest::class.java) != null
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                    .message("OK").body("<html><body>A public page.</body></html>".toResponseBody()).build()
            }.build()
            val args = buildJsonObject {
                put("url", "https://article.example/reference")
                put("mode", "text")
            }
            assertTrue(SearXNGService.scrape(args, SearchCommonOptions(), bearerProfile).isSuccess)
            assertEquals("article.example", host)
            assertNull(auth)
            assertTrue(tagged)
        } finally {
            SearchService.httpClient = original
        }
    }

    private fun searXngSearchClient(request: okhttp3.Request) = client.searXngSearchClient(request)
}
