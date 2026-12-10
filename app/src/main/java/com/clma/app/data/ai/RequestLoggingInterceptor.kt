package com.clma.app.data.ai

import com.clma.ai.provider.NativeResponsesCompactionRequest
import com.clma.ai.util.RequestTooLargeException
import com.clma.common.android.LogCorrelation
import com.clma.common.android.LogEntry
import com.clma.common.android.LogLevel
import com.clma.common.android.Logging
import com.clma.search.PrivateSearXNGRequest
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import java.io.IOException
import java.util.WeakHashMap
import kotlin.uuid.Uuid

/**
 * Records every HTTP call for the Logs screen.
 *
 * This runs on OkHttp's dispatcher threads. For an enqueued call (every SSE stream) OkHttp
 * rethrows anything that is not an [IOException] from there, which kills the whole process.
 * So nothing in here may throw anything but [IOException]: body capture is bounded and
 * best-effort, and a non-IO failure from the rest of the chain is surfaced as an IOException
 * (the original kept as the cause) so it reaches the caller as an ordinary request failure.
 */
class RequestLoggingInterceptor(private val captureBodies: Boolean = true) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.tag(PrivateSearXNGRequest::class.java) != null) {
            // This request may carry a private query, credentials or a sensitive response.
            return try {
                chain.proceed(request)
            } catch (e: IOException) {
                throw e // The SearXNG caller turns it into a non-sensitive error.
            } catch (_: Throwable) {
                throw IOException("Private SearXNG request failed")
            }
        }
        val startTime = System.nanoTime()
        val correlation = synchronized(correlations) { correlations[chain.call()] } ?: Logging.currentCorrelation()
        val requestBytes = runCatching {
            val body = request.body
            if (body == null) 0L else body.contentLength().takeIf { it >= 0 }
        }.getOrNull()

        // Always record failure metadata, even when request recording is off.
        val loggingEnabled = runCatching { Logging.isRequestLoggingEnabled() }.getOrDefault(false)
        val requestHeaders = runCatching { request.headers.toMap() }.getOrDefault(emptyMap())
        // Bodies carry prompts and tool output; only keep them when the user opted in.
        val metadataOnly = request.tag(OAuthRequest::class.java) != null ||
            request.tag(NativeResponsesCompactionRequest::class.java) != null
        val captureUntilMs = Logging.fullContent.value.takeIf { captureBodies && loggingEnabled && !metadataOnly }
        fun requestPreview(): String? =
            if (captureUntilMs != null && Logging.fullContent.value == captureUntilMs) {
                captureRequestBody(request)
            } else {
                null
            }
        val logId = Uuid.random()

        val response: Response
        try {
            response = chain.proceed(request)
        } catch (e: Throwable) {
            safeLog(captureUntilMs) {
                LogEntry.RequestLog(
                    tag = "HTTP",
                    url = request.url.toString(),
                    method = request.method,
                    requestHeaders = requestHeaders,
                    requestBody = requestPreview(),
                    requestBytes = requestBytes,
                    correlation = correlation,
                    durationMs = (System.nanoTime() - startTime) / 1_000_000,
                    error = if (metadataOnly) e.javaClass.name else e.message ?: e.javaClass.name,
                    level = LogLevel.ERROR,
                ) to true
            }
            throw asIOException(e)
        }

        val durationMs = (System.nanoTime() - startTime) / 1_000_000
        val failed = response.code >= 400
        safeLog(captureUntilMs) {
            LogEntry.RequestLog(
                id = logId,
                tag = "HTTP",
                url = request.url.toString(),
                method = request.method,
                requestHeaders = requestHeaders,
                requestBody = requestPreview(),
                requestBytes = requestBytes,
                correlation = correlation,
                responseCode = response.code,
                responseHeaders = response.headers.toMap(),
                durationMs = durationMs,
                error = when {
                    !failed -> null
                    metadataOnly -> "HTTP ${response.code}"
                    else -> "HTTP ${response.code} ${response.message}"
                },
                level = if (failed) LogLevel.ERROR else LogLevel.INFO,
            ) to failed
        }

        if (captureUntilMs == null) return response
        return runCatching {
            withResponsePreview(response, logId, captureUntilMs)
        }.getOrElse {
            Logging.discardResponsePreview(logId)
            response
        }
    }

    private fun withResponsePreview(response: Response, logId: Uuid, captureUntilMs: Long): Response {
        val body = response.body
        val type = body.contentType()
        val eventStream = type?.type == "text" && type.subtype == "event-stream"
        val json = type?.subtype?.let { it == "json" || it.endsWith("+json") } == true
        return if ((eventStream || json) && Logging.startResponsePreview(logId, captureUntilMs)) {
            response.newBuilder().body(previewBody(body, logId, eventStream)).build()
        } else {
            response
        }
    }

    private fun previewBody(body: ResponseBody, id: Uuid, eventStream: Boolean): ResponseBody = object : ResponseBody() {
        private val previewSource = object : ForwardingSource(body.source()) {
            private var capturing = true

            override fun read(sink: Buffer, byteCount: Long): Long {
                val offset = sink.size
                val read = super.read(sink, byteCount)
                if (capturing) {
                    capturing = runCatching {
                        Logging.captureResponseBytes(id, sink, offset, read, complete = read == -1L, eventStream = eventStream)
                    }.getOrDefault(false)
                }
                return read
            }

            override fun close() {
                try {
                    super.close()
                } finally {
                    if (capturing && eventStream) {
                        runCatching { Logging.captureResponseBytes(id, Buffer(), 0, 0, complete = true, eventStream = true) }
                    }
                    Logging.discardResponsePreview(id)
                }
            }
        }.buffer()

        override fun contentType() = body.contentType()
        override fun contentLength() = body.contentLength()
        override fun source() = previewSource
    }

    private inline fun safeLog(captureUntilMs: Long?, build: () -> Pair<LogEntry.RequestLog, Boolean>) {
        try {
            val (entry, force) = build()
            Logging.logRequest(entry, force = force, captureUntilMs = captureUntilMs)
        } catch (_: Throwable) {
            // Logging is diagnostics only; it must never fail the request or the process.
        }
    }

    private fun okhttp3.Headers.toMap(): Map<String, String> {
        // Redaction is centralized at Logging.logRequest before storage or presentation.
        return names().associateWith { get(it).orEmpty() }
    }

    companion object {
        private val correlations = WeakHashMap<Call, LogCorrelation>()

        // OkHttp creates the listener on the caller's thread, before dispatching the call.
        val correlationListener = EventListener.Factory { call ->
            synchronized(correlations) { correlations[call] = Logging.currentCorrelation() }
            EventListener.NONE
        }

        /** Bodies above this size (bytes) are not copied; a placeholder is logged instead. */
        const val MAX_CAPTURED_BODY_BYTES = 32L * 1024

        /**
         * Copies the request body for the log only when its size is known and small. Never
         * throws: an unknown length, a one-shot/duplex body, or any failure yields null or a
         * placeholder.
         */
        internal fun captureRequestBody(request: Request): String? = try {
            val body = request.body
            when {
                body == null -> null
                body.isDuplex() || body.isOneShot() -> null
                else -> {
                    val length = body.contentLength()
                    when {
                        length < 0 -> null
                        length > MAX_CAPTURED_BODY_BYTES -> Logging.omittedBodyPlaceholder(length)
                        else -> Buffer().also { body.writeTo(it) }.readUtf8()
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }

        /**
         * IOExceptions (including OkHttp's cancellation, which is an IOException "Canceled")
         * pass through untouched; anything else is wrapped so OkHttp reports it to the
         * callback instead of rethrowing it on the dispatcher thread.
         */
        internal fun asIOException(e: Throwable): IOException = when (e) {
            is IOException -> e
            // Still an IOException (so OkHttp's dispatcher thread never rethrows it and kills
            // the process), but a marked one: the retry policy refuses RequestTooLargeException,
            // because rebuilding the same request runs out of memory again.
            is OutOfMemoryError -> RequestTooLargeException("${e.javaClass.name}: ${e.message}", e)
            else -> IOException("${e.javaClass.name}: ${e.message}", e)
        }
    }
}
