package com.clma.search

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.clma.ai.core.InputSchema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.uuid.Uuid

// Plumbing shared by the HTTP-backed search providers: tool-schema building, argument
// reading, request sending and the "get an API key" link shown in settings.

internal const val QUERY_HINT = "search keyword"
internal const val URL_HINT = "url to scrape"

/** Builds the JSON-schema object a provider advertises to the model. Property order is kept. */
internal class ToolSchemaBuilder {
    private val properties = LinkedHashMap<String, JsonElement>()
    private val mandatory = ArrayList<String>()

    private fun declare(name: String, isRequired: Boolean, spec: JsonObject) {
        properties[name] = spec
        if (isRequired) mandatory += name
    }

    fun string(name: String, description: String, required: Boolean = false, oneOf: List<String>? = null) =
        declare(name, required, buildJsonObject {
            put("type", "string")
            put("description", description)
            if (oneOf != null) put("enum", buildJsonArray { oneOf.forEach { add(JsonPrimitive(it)) } })
        })

    fun integer(name: String, description: String, minimum: Int? = null, maximum: Int? = null) =
        declare(name, false, buildJsonObject {
            put("type", "integer")
            put("description", description)
            if (minimum != null) put("minimum", minimum)
            if (maximum != null) put("maximum", maximum)
        })

    fun boolean(name: String, description: String) =
        declare(name, false, buildJsonObject {
            put("type", "boolean")
            put("description", description)
        })

    fun stringArray(name: String, description: String, required: Boolean = false) =
        declare(name, required, buildJsonObject {
            put("type", "array")
            put("description", description)
            put("items", buildJsonObject { put("type", "string") })
        })

    fun build(): InputSchema.Obj = InputSchema.Obj(properties = JsonObject(properties), required = mandatory.toList())
}

internal inline fun toolSchema(block: ToolSchemaBuilder.() -> Unit): InputSchema.Obj =
    ToolSchemaBuilder().apply(block).build()

/** The common "just a query" search schema. */
internal fun querySchema(description: String = QUERY_HINT): InputSchema.Obj =
    toolSchema { string("query", description, required = true) }

/** The common "just a url" scrape schema. */
internal fun urlSchema(description: String = URL_HINT): InputSchema.Obj =
    toolSchema { string("url", description, required = true) }

/** String value of [key], or null when absent, JSON null, or not a primitive. */
internal fun JsonObject.textArg(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.requiredTextArg(key: String): String = textArg(key) ?: error("$key is required")

/** Non-blank strings of an array argument (non-string entries are skipped); null when not an array. */
internal fun JsonObject.textListArg(key: String): List<String>? = (this[key] as? JsonArray)
    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }

/** Picks one key out of a possibly multi-key field, rotating per provider instance. */
internal fun rotatedKey(keys: String, instanceId: Uuid): String =
    SearchService.keyRoulette.next(keys, instanceId.toString())

/** Runs a provider operation off the main thread, folding every failure into the [Result]. */
internal suspend fun <T> providerCall(block: suspend () -> T): Result<T> =
    withContext(Dispatchers.IO) { runCatching { block() } }

internal fun <T> scrapeUnsupported(provider: String): Result<T> =
    Result.failure(Exception("Scraping is not supported for $provider"))

/** A fully read HTTP answer. */
internal class HttpReply(val code: Int, val message: String, val body: String) {
    val ok: Boolean get() = code in 200..299
}

internal suspend fun send(request: Request): HttpReply =
    SearchService.httpClient.newCall(request).await().use { HttpReply(it.code, it.message, it.body.string()) }

/**
 * A POST carrying [payload] as JSON text. [mediaType] null leaves the body untyped, so only an
 * explicit Content-Type in [headers] is sent (some providers were always called that way).
 */
internal fun jsonPost(
    url: String,
    payload: JsonElement,
    headers: Map<String, String> = emptyMap(),
    mediaType: MediaType? = null,
): Request = Request.Builder()
    .url(url)
    .post(payload.toString().toRequestBody(mediaType))
    .apply { headers.forEach { (k, v) -> addHeader(k, v) } }
    .build()

internal inline fun <reified T> HttpReply.decoded(): T = SearchService.json.decodeFromString(body)

/** Button that opens the page where the user gets an API key for a provider. */
@Composable
internal fun ApiKeyLink(url: String) {
    val opener = LocalUriHandler.current
    TextButton(onClick = { opener.openUri(url) }) {
        Text(stringResource(R.string.click_to_get_api_key))
    }
}
