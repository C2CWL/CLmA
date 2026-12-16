package com.clma.oauth

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64

class OAuthHttpClientSpecTest {
    private val seen = mutableListOf<Request>()
    private var replyCode = 200
    private var replyBody = "{}"

    private val client = OAuthHttpClient(
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                seen += chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(replyCode)
                    .message("x")
                    .body(replyBody.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
    )

    private fun Request.bodyText(): String = Buffer().also { body!!.writeTo(it) }.readUtf8()

    private fun Request.formPairs(): List<Pair<String, String>> = bodyText().split('&').map {
        val (k, v) = it.split('=', limit = 2)
        URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
    }

    @Test
    fun pkceChallengeIsS256OfVerifier() {
        val pkce = client.generatePkce()
        assertEquals(43, pkce.verifier.length)
        assertTrue(pkce.verifier.matches(Regex("[A-Za-z0-9_-]+")))
        val expected = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(pkce.verifier.toByteArray()))
        assertEquals(expected, pkce.challenge)
        assertNotEquals(pkce.verifier, client.generatePkce().verifier)
    }

    @Test
    fun stateIsRandomUrlSafeToken() {
        val a = client.generateState()
        assertEquals(22, a.length)
        assertTrue(a.matches(Regex("[A-Za-z0-9_-]+")))
        assertNotEquals(a, client.generateState())
    }

    @Test
    fun authorizationUrlOmitsBlankScopeAndKeepsParameterOrder() {
        val url = client.buildAuthorizationUrl(
            OAuthHttpClient.AuthorizationRequest(
                authorizationEndpoint = "https://auth.example.com/authorize",
                clientId = "c",
                redirectUri = "http://localhost:1/cb",
                pkce = OAuthHttpClient.Pkce("v", "ch"),
                state = "s",
                scope = "  ",
            )
        ).toHttpUrl()
        assertEquals(
            listOf("response_type", "client_id", "redirect_uri", "code_challenge", "code_challenge_method", "state"),
            url.queryParameterNames.toList(),
        )
        assertNull(url.queryParameter("scope"))
    }

    @Test(expected = IllegalStateException::class)
    fun authorizationUrlRejectsInvalidEndpoint() {
        client.buildAuthorizationUrl(
            OAuthHttpClient.AuthorizationRequest("not a url", "c", "r", OAuthHttpClient.Pkce("v", "c"), "s")
        )
    }

    @Test
    fun codeExchangePostsOrderedForm() = runBlocking {
        replyBody = """{"access_token":"at","expires_in":60,"refresh_token":"rt","extra":1}"""
        val token = client.exchangeAuthorizationCode(
            OAuthHttpClient.AuthorizationCodeTokenRequest(
                tokenEndpoint = "https://auth.example.com/token",
                clientId = "cid",
                clientSecret = "sec",
                code = "the code",
                codeVerifier = "ver",
                redirectUri = "http://localhost:9/cb",
                resources = listOf("https://r1", "https://r2"),
                additionalParameters = mapOf("audience" to "a"),
            )
        )
        assertEquals("at", token.accessToken)
        assertEquals("Bearer", token.tokenType)
        assertEquals(60L, token.expiresIn)
        assertEquals("rt", token.refreshToken)
        val req = seen.single()
        assertEquals("POST", req.method)
        assertEquals("application/json", req.header("Accept"))
        assertEquals(
            listOf(
                "grant_type" to "authorization_code",
                "code" to "the code",
                "redirect_uri" to "http://localhost:9/cb",
                "client_id" to "cid",
                "code_verifier" to "ver",
                "client_secret" to "sec",
                "resource" to "https://r1",
                "resource" to "https://r2",
                "audience" to "a",
            ),
            req.formPairs(),
        )
    }

    @Test
    fun refreshSkipsBlankSecretAndIncludesScope() = runBlocking {
        replyBody = """{"access_token":"new","token_type":"DPoP"}"""
        val token = client.refreshToken(
            OAuthHttpClient.RefreshTokenRequest(
                tokenEndpoint = "https://auth.example.com/token",
                clientId = "cid",
                clientSecret = "",
                refreshToken = "rt",
                scope = "read",
            )
        )
        assertEquals("DPoP", token.tokenType)
        assertNull(token.refreshToken)
        assertEquals(
            listOf("grant_type" to "refresh_token", "refresh_token" to "rt", "client_id" to "cid", "scope" to "read"),
            seen.single().formPairs(),
        )
    }

    @Test
    fun registrationSendsJsonWithDefaultsAndNoNullScope() = runBlocking {
        replyBody = """{"client_id":"abc"}"""
        val result = client.registerClient(
            "https://auth.example.com/register",
            OAuthHttpClient.ClientRegistrationRequest(clientName = "CLmA", redirectUris = listOf("http://localhost:1/cb")),
        )
        assertEquals("abc", result.clientId)
        assertNull(result.clientSecret)
        val body = seen.single().bodyText()
        assertEquals(
            """{"client_name":"CLmA","redirect_uris":["http://localhost:1/cb"],"grant_types":["authorization_code","refresh_token"],"response_types":["code"],"token_endpoint_auth_method":"none"}""",
            body,
        )
        assertFalse(body.contains("scope"))
    }

    @Test
    fun errorStatusBecomesIOExceptionWithTruncatedBody() = runBlocking {
        replyCode = 401
        replyBody = "x".repeat(500)
        try {
            client.refreshToken(OAuthHttpClient.RefreshTokenRequest("https://auth.example.com/token", "c", refreshToken = "r"))
            fail("expected IOException")
        } catch (e: IOException) {
            assertEquals("HTTP 401 for https://auth.example.com/token: " + "x".repeat(300), e.message)
        }
    }
}
