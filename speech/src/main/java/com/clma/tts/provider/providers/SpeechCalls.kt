package com.clma.tts.provider.providers

import android.util.Log
import com.clma.common.http.SseEvent
import com.clma.common.http.sseFlow
import com.clma.tts.model.AudioChunk
import com.clma.tts.net.SpeechHttp
import com.clma.tts.provider.TTSProviderException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.transformWhile
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

// Shared plumbing for the HTTP speech vendors.

private val jsonType = "application/json".toMediaType()

internal fun bearer(apiKey: String): Pair<String, String> = "Authorization" to "Bearer $apiKey"

internal fun postJson(
    url: String,
    payload: JsonObject,
    vararg headers: Pair<String, String>,
): Request {
    val builder = Request.Builder().url(url)
    for ((name, value) in headers) builder.addHeader(name, value)
    return builder.post(payload.toString().toRequestBody(jsonType)).build()
}

/** Default wording for a failed vendor call: "<vendor> request failed: <code> <reason>". */
internal fun plainFailure(vendor: String): (Int, String, String) -> String =
    { code, reason, _ -> "$vendor request failed: $code $reason" }

/**
 * Executes [call] through the app-wide speech client. A 2xx reply is returned open for the caller
 * to consume and close; anything else is closed and raised as [TTSProviderException].
 */
internal fun openChecked(
    call: Request,
    logTag: String,
    readTimeoutSeconds: Long,
    describe: (code: Int, reason: String, body: String) -> String,
): Response {
    val reply = SpeechHttp.client(readTimeoutSeconds).newCall(call).execute()
    if (reply.isSuccessful) return reply
    throw reply.use {
        val detail = runCatching { it.body.string() }.getOrDefault("")
        Log.e(logTag, "HTTP ${it.code} ${it.message} $detail")
        TTSProviderException(describe(it.code, it.message, detail), it.code)
    }
}

/** Runs a one-shot request and returns the entire response body. */
internal fun downloadClip(
    call: Request,
    vendor: String,
    logTag: String,
    readTimeoutSeconds: Long = 120,
): ByteArray = openChecked(call, logTag, readTimeoutSeconds, plainFailure(vendor)).use { it.body.bytes() }

/**
 * Streams an SSE response and maps each event to audio with [step]. The stream ends after a chunk
 * marked [AudioChunk.isLast] or when the server closes it. Events are buffered without limit so a
 * fast burst of audio is never dropped.
 */
internal fun sseAudio(
    call: Request,
    readTimeoutSeconds: Long,
    step: (SseEvent) -> AudioChunk?,
): Flow<AudioChunk> = SpeechHttp.client(readTimeoutSeconds).sseFlow(call)
    .buffer(Channel.UNLIMITED)
    .transformWhile { event ->
        val chunk = step(event)
        if (chunk != null) emit(chunk)
        chunk?.isLast != true
    }

/** Raises the failure carried by an SSE [SseEvent.Failure], keeping the HTTP status when known. */
internal fun streamFailure(vendor: String, event: SseEvent.Failure): Nothing {
    val code = event.response?.code
    if (code != null) {
        throw TTSProviderException("$vendor streaming failed: HTTP $code", code, event.throwable)
    }
    throw event.throwable ?: Exception("$vendor streaming failed")
}
