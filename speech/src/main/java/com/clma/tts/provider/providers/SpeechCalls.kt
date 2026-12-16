package com.clma.tts.provider.providers

import android.util.Log
import com.clma.tts.net.SpeechHttp
import com.clma.tts.provider.TTSProviderException
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// Shared plumbing for vendors that take one JSON POST and answer with the whole clip.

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

/**
 * Sends [call] through the app-wide speech client and returns the complete body.
 * A non-2xx answer becomes a [TTSProviderException] reading "<vendor> request failed: <code> <reason>".
 */
internal fun downloadClip(
    call: Request,
    vendor: String,
    logTag: String,
    readTimeoutSeconds: Long = 120,
): ByteArray = SpeechHttp.client(readTimeoutSeconds).newCall(call).execute().use { reply ->
    if (!reply.isSuccessful) {
        val detail = runCatching { reply.body.string() }.getOrDefault("")
        Log.e(logTag, "HTTP ${reply.code} ${reply.message} $detail")
        throw TTSProviderException(
            message = "$vendor request failed: ${reply.code} ${reply.message}",
            statusCode = reply.code,
        )
    }
    reply.body.bytes()
}
