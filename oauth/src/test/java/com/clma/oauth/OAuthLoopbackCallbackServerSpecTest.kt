package com.clma.oauth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class OAuthLoopbackCallbackServerSpecTest {
    private val http = OkHttpClient()

    private suspend fun get(url: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { it.code to it.body.string() }
    }

    @Test
    fun constructorValidatesPortAndPath() {
        listOf(
            { OAuthLoopbackCallbackServer(port = -1) },
            { OAuthLoopbackCallbackServer(port = 65536) },
            { OAuthLoopbackCallbackServer(callbackPath = "cb") },
            { OAuthLoopbackCallbackServer(callbackPath = "//cb") },
            { OAuthLoopbackCallbackServer(callbackPath = "/cb?x=1") },
            { OAuthLoopbackCallbackServer(callbackPath = "/cb#f") },
        ).forEach { make ->
            try {
                make()
                fail("expected IllegalArgumentException")
            } catch (ignored: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun redirectUriUsesLocalhostAndPath() = runBlocking {
        val session = OAuthLoopbackCallbackServer(callbackPath = "/mcp/cb").openSession("s1")
        try {
            assertTrue(session.redirectUri.matches(Regex("http://localhost:\\d+/mcp/cb")))
        } finally {
            session.close()
        }
    }

    @Test
    fun blankAndDuplicateStatesAreRejected() = runBlocking {
        val server = OAuthLoopbackCallbackServer()
        try {
            server.openSession(" ")
            fail()
        } catch (ignored: IllegalArgumentException) {
        }
        val first = server.openSession("dup")
        try {
            server.openSession("dup")
            fail()
        } catch (ignored: IllegalStateException) {
        } finally {
            first.close()
        }
    }

    @Test
    fun missingCodeAndErrorIsBadRequestAndSecondCallbackConflicts() = runBlocking {
        val server = OAuthLoopbackCallbackServer()
        val session = server.openSession("st")
        try {
            assertEquals(400, get(session.redirectUri + "?state=st").first)
            assertEquals(400, get(session.redirectUri + "?code=c").first)
            val (code, body) = get(session.redirectUri + "?state=st&error=access_denied&error_description=nope")
            assertEquals(200, code)
            assertTrue(body.contains("Authorization failed"))
            assertEquals(409, get(session.redirectUri + "?state=st&code=c").first)
            val cb = session.awaitCallback(1.seconds)
            assertNotNull(cb)
            assertNull(cb!!.code)
            assertEquals("access_denied", cb.error)
            assertEquals("nope", cb.errorDescription)
        } finally {
            session.close()
        }
    }

    @Test
    fun concurrentSessionsAreRoutedByStateAndTimeoutReturnsNull() = runBlocking {
        val server = OAuthLoopbackCallbackServer()
        val a = server.openSession("a")
        val b = server.openSession("b")
        try {
            assertEquals(a.redirectUri, b.redirectUri)
            assertEquals(200, get(b.redirectUri + "?state=b&code=cb").first)
            assertEquals("cb", b.awaitCallback(1.seconds)?.code)
            assertNull(a.awaitCallback(50.milliseconds))
        } finally {
            a.close()
            b.close()
            a.close()
        }
    }

    @Test
    fun serverRestartsAfterAllSessionsClose() = runBlocking {
        val server = OAuthLoopbackCallbackServer()
        server.openSession("one").close()
        val again = server.openSession("one")
        try {
            val (code, body) = get(again.redirectUri + "?state=one&code=z")
            assertEquals(200, code)
            assertTrue(body.contains("Authorization complete"))
        } finally {
            again.close()
        }
    }
}
