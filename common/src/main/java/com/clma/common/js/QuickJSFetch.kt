package com.clma.common.js

import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.QuickJSContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

private val wireFormat = Json { ignoreUnknownKeys = true }

@Serializable
private data class HttpResponseDto(
    val status: Int,
    val ok: Boolean,
    val statusText: String,
    val body: String,
)

fun QuickJSContext.injectFetch(httpClient: OkHttpClient) {
    val transport = httpClient.newBuilder().callTimeout(30L, TimeUnit.SECONDS).build()
    globalObject.setProperty("__httpRequest", JSCallFunction { args ->
        val target = args[0] as? String ?: error("url is required")
        val verb = (args[1] as? String ?: "GET").uppercase()
        val request = buildRequest(target, verb, args[2] as? String, args[3] as? String)
        transport.newCall(request).execute().serializeForScript()
    })
    evaluate(fetchScript)
}

private fun buildRequest(target: String, verb: String, fields: String?, payload: String?): Request {
    val builder = Request.Builder().url(target)
    val headers = fields?.takeUnless { it.isBlank() || it == "null" }
        ?.let { wireFormat.parseToJsonElement(it).jsonObject }
    var mime = "application/json"
    if (headers != null) {
        for ((name, element) in headers) {
            val value = element.jsonPrimitive.content
            builder.addHeader(name, value)
            if (name == "Content-Type") mime = value
        }
    }
    val type = mime.toMediaType()
    val content = when (verb) {
        "GET", "HEAD" -> null
        "POST", "PUT", "PATCH" -> payload.orEmpty()
        else -> payload
    }
    return builder.method(verb, content?.toRequestBody(type)).build()
}

private fun Response.serializeForScript(): String {
    val value = readBoundedBody(this, 256 * 1024)
    val status = code
    val label = message
    close()
    return wireFormat.encodeToString(HttpResponseDto(status, status in 200..299, label, value))
}

internal fun readBoundedBody(response: Response, capBytes: Int): String {
    val encoding = response.body.contentType()?.charset() ?: Charsets.UTF_8
    val stream = response.body.byteStream()
    val bytes = ByteArrayOutputStream(minOf(8192, capBytes))
    val chunk = ByteArray(8192)
    while (bytes.size() < capBytes) {
        val available = capBytes - bytes.size()
        val count = stream.read(chunk, 0, minOf(available, chunk.size))
        if (count < 0) break
        bytes.write(chunk, 0, count)
    }
    return String(bytes.toByteArray(), encoding)
}

private const val fetchScript = """
globalThis.fetch = function(url, options) {
    var init = options || {};
    var verb = (init.method || "GET").toUpperCase();
    var fields = init.headers ? JSON.stringify(init.headers) : null;
    var value = init.body;
    switch (typeof value) {
        case "string": break;
        case "object":
            if (value !== null) value = JSON.stringify(value);
            break;
        default: value = null;
    }

    var reply = __httpRequest(url, verb, fields, value);
    var parsed = JSON.parse(reply);
    return {
        status: parsed.status,
        ok: parsed.ok,
        statusText: parsed.statusText,
        url: url,
        _body: parsed.body,
        text: function() { return this._body; },
        json: function() { return JSON.parse(this._body); }
    };
};
"""
