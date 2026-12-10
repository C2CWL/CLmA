package com.clma.app.data.ai

import com.clma.ai.provider.NativeResponsesCompactionRequest
import com.clma.common.android.LogCorrelation
import com.clma.common.android.Logging
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.BufferedSink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import kotlin.uuid.Uuid

/**
 * The interceptor runs on OkHttp dispatcher threads, where any non-IOException kills the
 * process, and it used to copy every request body (whole conversations) into memory.
 */
class RequestLoggingInterceptorTest {

    private val json = "application/json".toMediaType()

    @Before
    fun setUp() {
        Logging.clear()
        Logging.setRequestLoggingEnabled(true)
        Logging.setFullContentEnabled(false)
    }

    @After
    fun tearDown() {
        Logging.setFullContentEnabled(false)
        Logging.setRequestLoggingEnabled(true)
        Logging.clear()
    }

    /** A body that fails the test if anyone tries to read it. */
    private class HugeBody(private val size: Long) : RequestBody() {
        var written = false
        override fun contentType(): MediaType? = null
        override fun contentLength(): Long = size
        override fun writeTo(sink: BufferedSink) {
            written = true
            throw AssertionError("oversized body must not be copied")
        }
    }

    private class UnknownLengthBody : RequestBody() {
        var written = false
        override fun contentType(): MediaType? = null
        override fun contentLength(): Long = -1
        override fun writeTo(sink: BufferedSink) {
            written = true
            sink.writeUtf8("streamed")
        }
    }

    private fun post(body: RequestBody) = Request.Builder()
        .url("https://api.example.com/v1/chat/completions")
        .post(body)
        .build()

    /** Minimal chain with a real call so the correlation listener can run. */
    private fun chain(
        request: Request,
        call: Call = OkHttpClient().newCall(request),
        proceed: (Request) -> Response,
    ): Interceptor.Chain =
        Proxy.newProxyInstance(
            Interceptor.Chain::class.java.classLoader,
            arrayOf(Interceptor.Chain::class.java),
        ) { _, method, args ->
            when (method.name) {
                "request" -> request
                "call" -> call
                "proceed" -> proceed(args!![0] as Request)
                else -> throw UnsupportedOperationException(method.name)
            }
        } as Interceptor.Chain

    private fun ok(request: Request) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body("{}".toResponseBody(json))
        .build()

    @Test
    fun `HTTP entries keep the caller correlation across the dispatcher boundary`() = runBlocking {
        val client = OkHttpClient.Builder()
            .eventListenerFactory(RequestLoggingInterceptor.correlationListener)
            .build()
        val request = post("""{"a":1}""".toRequestBody(json))
        val correlation = LogCorrelation(Uuid.random())
        val call = withContext(Logging.correlationContext(correlation)) { client.newCall(request) }

        RequestLoggingInterceptor().intercept(chain(request, call, ::ok))

        val entry = Logging.getRequestLogs().single()
        assertEquals(correlation, entry.correlation)
        assertEquals(7L, entry.requestBytes)
        assertNull(entry.requestBody)
    }

    @Test
    fun `response preview follows caller reads and is cleared when capture turns off`() {
        Logging.setFullContentEnabled(true)
        val request = post("""{"a":1}""".toRequestBody(json))
        val original = """{"text":"hello test@example.org +1 (415) 555-2671 sk-123456789secret","access_token":"private"}"""
        val response = RequestLoggingInterceptor().intercept(chain(request) {
            ok(it).newBuilder().body(original.toResponseBody(json)).build()
        })
        assertNull(Logging.getRequestLogs().single().responseBody)
        assertEquals(original, response.body.string())
        val preview = Logging.getRequestLogs().single().responseBody.orEmpty()
        assertTrue(preview.contains("hello"))
        listOf("test@example.org", "555-2671", "sk-123456789secret", "private").forEach {
            assertFalse(preview.contains(it))
        }
        Logging.setFullContentEnabled(false)
        assertNull(Logging.getRequestLogs().single().responseBody)
    }

    @Test
    fun `a pending preview is discarded when capture turns off`() {
        Logging.setFullContentEnabled(true)
        val request = post("""{"a":1}""".toRequestBody(json))
        val original = """{"text":"response after capture turns off"}"""
        val response = RequestLoggingInterceptor().intercept(chain(request) {
            ok(it).newBuilder().body(original.toResponseBody(json)).build()
        })
        Logging.setFullContentEnabled(false)
        Logging.setFullContentEnabled(true)
        assertEquals(original, response.body.string())
        assertNull(Logging.getRequestLogs().single().responseBody)
    }

    @Test
    fun `oauth exchanges keep correlation and omit credential bodies`() = runBlocking {
        Logging.setFullContentEnabled(true)
        val request = post("""{"a":1}""".toRequestBody(json)).newBuilder().oauthRequest().build()
        val client = OkHttpClient.Builder().eventListenerFactory(RequestLoggingInterceptor.correlationListener).build()
        val correlation = LogCorrelation(Uuid.random())
        val call = withContext(Logging.correlationContext(correlation)) { client.newCall(request) }
        val response = RequestLoggingInterceptor().intercept(chain(request, call, ::ok))
        assertEquals("{}", response.body.string())
        val entry = Logging.getRequestLogs().single()
        assertEquals(correlation, entry.correlation)
        assertNull(entry.requestBody)
        assertNull(entry.responseBody)
    }

    @Test
    fun `native compact and replay requests omit both bodies even with capture enabled`() {
        Logging.setFullContentEnabled(true)
        val request = post("""{"input":"retained history"}""".toRequestBody(json)).newBuilder()
            .tag(NativeResponsesCompactionRequest::class.java, NativeResponsesCompactionRequest)
            .build()
        val original = """{"output":[{"type":"compaction","encrypted_content":"test-state"}]}"""
        val response = RequestLoggingInterceptor().intercept(chain(request) {
            ok(it).newBuilder().body(original.toResponseBody(json)).build()
        })
        assertEquals(original, response.body.string())
        val entry = Logging.getRequestLogs().single()
        assertEquals(200, entry.responseCode)
        assertNull(entry.requestBody)
        assertNull(entry.responseBody)
    }

    @Test
    fun `streamed previews retain complete event metrics and mask split strings`() {
        Logging.setFullContentEnabled(true)
        val request = post("""{"stream":true}""".toRequestBody(json))
        val events = """data: {"delta":"test@","count":7}""" + "\n\n" +
            """data: {"delta":"example.org"}""" + "\n\ndata: incomplete"
        val response = RequestLoggingInterceptor().intercept(chain(request) {
            ok(it).newBuilder().body(events.toResponseBody("text/event-stream".toMediaType())).build()
        })
        assertEquals(events, response.body.string())
        val preview = Logging.getRequestLogs().single().responseBody.orEmpty()
        assertTrue(preview.contains("\"count\":7"))
        listOf("test@", "example.org", "incomplete").forEach { assertFalse(preview.contains(it)) }
    }

    @Test
    fun `oversized response reaches the caller without being retained`() {
        Logging.setFullContentEnabled(true)
        val request = post("""{"a":1}""".toRequestBody(json))
        val original = "\"" + "x".repeat(RequestLoggingInterceptor.MAX_CAPTURED_BODY_BYTES.toInt()) + "\""
        val response = RequestLoggingInterceptor().intercept(chain(request) {
            ok(it).newBuilder().body(original.toResponseBody(json)).build()
        })
        assertEquals(original, response.body.string())
        assertEquals("[Incomplete or oversized response omitted]", Logging.getRequestLogs().single().responseBody)
    }

    @Test
    fun `small body is captured`() {
        val request = post("""{"hello":"world"}""".toRequestBody(json))
        assertEquals("""{"hello":"world"}""", RequestLoggingInterceptor.captureRequestBody(request))
    }

    @Test
    fun `oversized body is not copied and a placeholder is stored`() {
        Logging.setFullContentEnabled(true)
        val body = HugeBody(10L * 1024 * 1024)
        val request = post(body)

        val response = RequestLoggingInterceptor().intercept(chain(request, proceed = ::ok))

        assertEquals(200, response.code)
        assertFalse(body.written)
        val logged = Logging.getRequestLogs().single()
        assertEquals(Logging.omittedBodyPlaceholder(10L * 1024 * 1024), logged.requestBody)
    }

    @Test
    fun `body of unknown length is not read`() {
        val body = UnknownLengthBody()
        assertNull(RequestLoggingInterceptor.captureRequestBody(post(body)))
        assertFalse(body.written)
    }

    @Test
    fun `successful call is not recorded while recording is off`() {
        Logging.setRequestLoggingEnabled(false)
        val request = post("""{"a":1}""".toRequestBody(json))

        RequestLoggingInterceptor().intercept(chain(request, proceed = ::ok))

        assertTrue(Logging.getRequestLogs().isEmpty())
    }

    @Test
    fun `runtime exception from proceed surfaces as IOException`() {
        val request = post("""{"a":1}""".toRequestBody(json))
        val cause = IllegalStateException("bug further down the chain")
        try {
            RequestLoggingInterceptor().intercept(chain(request) { throw cause })
            fail("expected IOException")
        } catch (e: IOException) {
            assertSame(cause, e.cause)
        }
        // The failure is still recorded (forced), with the error message.
        val logged = Logging.getRequestLogs().single()
        assertEquals("bug further down the chain", logged.error)
    }

    @Test
    fun `IOException from proceed passes through unchanged`() {
        val request = post("""{"a":1}""".toRequestBody(json))
        val original = IOException("Canceled")
        try {
            RequestLoggingInterceptor().intercept(chain(request) { throw original })
            fail("expected IOException")
        } catch (e: IOException) {
            assertSame(original, e)
        }
    }
}
