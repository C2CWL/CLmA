package com.clma.app.data.chatgptplan

import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64

class ChatGptPlanTest {
    @Test fun publicClientUsesPkceAndExactDeviceLoopback() {
        val attempt = PlanAttempt(1455, "urn:uuid:test", state = "state", nonce = "nonce",
            verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
        val url = attempt.url()
        assertEquals("auth.openai.com", url.host)
        assertEquals("/api/accounts/authorize", url.encodedPath)
        assertEquals("dynamic_agent_client", url.queryParameter("client_id"))
        assertEquals("CLmA", url.queryParameter("agent_name_hint"))
        assertEquals("http://127.0.0.1:1455/auth/callback", url.queryParameter("redirect_uri"))
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", url.queryParameter("code_challenge"))
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        assertNull(url.queryParameter("client_secret"))
        assertTrue(url.queryParameter("scope")!!.split(" ").contains(PLAN_SCOPE))
    }

    @Test fun callbackRejectsMismatchesAndIgnoresUnrelatedRequests() {
        val attempt = PlanAttempt(1455, "urn:uuid:test", state = "correct")
        assertNull(attempt.callback("/auth/callback?state=wrong&code=test&client_id=oaiapp_new"))
        assertNull(attempt.callback("/auth/callback?state=correct&state=correct&code=test&client_id=oaiapp_new"))
        assertNull(attempt.callback("/callback?state=correct&code=test&client_id=oaiapp_new"))
        assertEquals(PlanCallback.Denied, attempt.callback("/auth/callback?state=correct&error=access_denied&code=test"))
        assertEquals(PlanCallback.Invalid, attempt.callback("/auth/callback?state=correct&code=test"))
        val result = attempt.callback("/auth/callback?state=correct&code=test&client_id=oaiapp_new") as PlanCallback.Code
        assertEquals("oaiapp_new", result.clientId)
        val returning = PlanAttempt(2341, "urn:uuid:test", "oaiapp_new", state = "correct")
        assertNull(returning.url().queryParameter("agent_name_hint"))
        assertEquals(PlanCallback.Invalid, returning.callback("/auth/callback?state=correct&code=test&client_id=oaiapp_other"))
        assertTrue(returning.callback("/auth/callback?state=correct&code=test") is PlanCallback.Code)
    }

    @Test fun listenerWaitsForTheMatchingBrowserCallback() = runBlocking {
        PlanLoopback().use { loopback ->
            val attempt = PlanAttempt(loopback.port, "urn:uuid:test", state = "correct")
            val result = async { withTimeout(3000) { loopback.waitFor(attempt) } }
            fun submit(state: String) = Socket("127.0.0.1", loopback.port).use { socket ->
                socket.soTimeout = 1500
                socket.getOutputStream().write(("GET /auth/callback?state=$state&code=fake&client_id=oaiapp_new HTTP/1.1\r\n" +
                    "Host: 127.0.0.1:${loopback.port}\r\n\r\n").toByteArray())
                socket.getInputStream().bufferedReader().readLine()
            }
            // The app scope remains alive while the browser is in front. These are synthetic GETs.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                assertEquals("HTTP/1.1 400 Bad Request", submit("wrong"))
                assertEquals("HTTP/1.1 200 OK", submit("correct"))
            }
            assertEquals("oaiapp_new", (result.await() as PlanCallback.Code).clientId)
        }
    }

    @Test fun jwtMustBeSignedForExactClientAndNonce() {
        val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val rsa = key.public as RSAPublicKey
        val enc = Base64.getUrlEncoder().withoutPadding()
        val jwks = Json.parseToJsonElement(
            """{"keys":[{"kid":"test","kty":"RSA","use":"sig","alg":"RS256",
                "n":"${enc.encodeToString(rsa.modulus.toByteArray())}",
                "e":"${enc.encodeToString(rsa.publicExponent.toByteArray())}"}]}""",
        ).jsonObject
        fun sign(audience: String = "oaiapp_test", exp: Long = 1100, unsigned: Boolean = false): String {
            val head = if (unsigned) """{"alg":"none","kid":"test"}""" else """{"alg":"RS256","kid":"test"}"""
            val body = """{"iss":"$PLAN_ISSUER","aud":"$audience","exp":$exp,
                "nonce":"nonce","sub":"example-user","email":"test@example.org","email_verified":true}"""
            val signed = "${enc.encodeToString(head.toByteArray())}.${enc.encodeToString(body.toByteArray())}"
            val sig = Signature.getInstance("SHA256withRSA").run {
                initSign(key.private)
                update(signed.toByteArray())
                this.sign()
            }
            return "$signed.${enc.encodeToString(sig)}"
        }
        val good = sign()
        assertEquals("example-user", validatePlanIdToken(good, jwks, "oaiapp_test", "nonce", 1000).subject)
        assertRejected { validatePlanIdToken(good, jwks, "oaiapp_test", "wrong", 1000) }
        assertRejected { validatePlanIdToken(sign("other"), jwks, "oaiapp_test", "nonce", 1000) }
        assertRejected { validatePlanIdToken(sign(exp = 999), jwks, "oaiapp_test", "nonce", 1000) }
        assertRejected { validatePlanIdToken(sign(unsigned = true), jwks, "oaiapp_test", "nonce", 1000) }
        val parts = good.split('.')
        val corrupted = Base64.getUrlDecoder().decode(parts[2]).also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertRejected { validatePlanIdToken("${parts[0]}.${parts[1]}.${enc.encodeToString(corrupted)}",
            jwks, "oaiapp_test", "nonce", 1000) }
    }

    @Test fun onlyKnownTerminalRefreshErrorsInvalidateTokens() {
        assertTrue(terminalPlanGrantError("refresh_token", 401, "refresh_token_reused"))
        assertTrue(terminalPlanGrantError("refresh_token", 400, "invalid_grant"))
        assertFalse(terminalPlanGrantError("refresh_token", 503, "invalid_grant"))
        assertFalse(terminalPlanGrantError("refresh_token", 401, "invalid_client"))
        assertFalse(terminalPlanGrantError("authorization_code", 400, "invalid_refresh_token"))
        assertTrue(terminalPlanGrantError("authorization_code", 400, "invalid_grant"))
    }

    @Test fun requestIsMinimumDirectResponsesPayload() {
        val body = planRequest(listOf(UIMessage.system("Act carefully"), UIMessage.user("Hi")), "example")
        assertEquals(setOf("model", "input", "store", "stream"), body.keys)
        assertEquals(JsonPrimitive(false), body["store"])
        assertEquals(JsonPrimitive(true), body["stream"])
        assertEquals(listOf(JsonPrimitive("developer"), JsonPrimitive("user")),
            body.getValue("input").jsonArray.map { it.jsonObject["role"] })
    }

    @Test fun catalogAndCompletionUseOfficialShape() {
        val catalog = Json.parseToJsonElement("""{"models":[
            {"slug":"listed","display_name":"First","visibility":"list"},
            {"slug":"hidden","visibility":"hide"},
            {"slug":"second","visibility":"list"}
        ]}""").jsonObject
        assertEquals(listOf("listed", "second"), planModels(catalog).map { it.modelId })
        val sse = PlanSse()
        val chunks = sse.event("""{"type":"response.output_text.delta","item_id":"message","content_index":0,"delta":"hi"}""")
        assertEquals(StreamChunk.TextDelta("message:0", "hi"), chunks.last())
        assertFalse(sse.completed)
        val end = sse.event("""{"type":"response.completed","response":{"id":"r","model":"listed","usage":{
            "input_tokens":10,"output_tokens":2,"total_tokens":12,"input_tokens_details":{"cached_tokens":4}
        }}}""")
        assertEquals(StreamChunk.Finish("stop", "r", "listed"), end.last())
        assertEquals(4, end.filterIsInstance<StreamChunk.Usage>().single().usage.cachedTokens)
        assertTrue(sse.completed)
        assertRejected { PlanSse().event("""{"type":"response.incomplete","response":{}}""") }
        assertFalse(PlanSse().apply { event("[DONE]") }.completed)
    }

    private fun assertRejected(block: () -> Unit) {
        assertTrue(runCatching(block).isFailure)
    }
}
