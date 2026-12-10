package com.clma.ai.provider

import com.clma.ai.core.TokenUsage
import com.clma.ai.util.mergeCustomHeaders
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonArray
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.MessageDigest
import kotlin.uuid.Uuid

private val incompatibleFields = setOf(
    "model", "input", "conversation", "previous_response_id", "context_management", "compaction_trigger", "truncation",
)

/** Compact and replay requests may contain retained raw items as well as the opaque state. */
object NativeResponsesCompactionRequest

/** An opaque replacement input window, not a text summary. Never log or display its items. */
@Serializable
data class NativeResponsesContext(
    val providerId: Uuid,
    val model: String,
    val routeFingerprint: String,
    val items: JsonArray,
) {
    @Transient val wireBytes = items.toString().encodeToByteArray().size
    // The endpoint's output usage is not the size of the entire returned window.
    // This wire-size estimate is for local budgeting only, never for billing.
    @Transient val estimatedTokens = (wireBytes.toLong() + 3) / 4

    fun matches(provider: ProviderSetting.OpenAI, params: TextGenerationParams): Boolean =
        providerId == provider.id && model == params.model.modelId &&
            routeFingerprint == provider.nativeResponsesCompactionRoute(params)

    override fun toString(): String = "NativeResponsesContext(items=${items.size})"
}

data class NativeResponsesCompactionResult(val context: NativeResponsesContext, val usage: TokenUsage?)

/** One official Responses API project/key; a relay, OAuth, or key rotation cannot replay it. */
fun ProviderSetting.OpenAI.nativeResponsesCompactionRoute(params: TextGenerationParams): String? {
    if (!enabled || !useResponseApi || responsesPath != "/responses" ||
        params.customBody.any { it.key in incompatibleFields }
    ) return null
    val endpoint = baseUrl.toHttpUrlOrNull() ?: return null
    if (!endpoint.isHttps || endpoint.host != "api.openai.com" || endpoint.port != 443 ||
        endpoint.encodedPath.trimEnd('/') != "/v1" || endpoint.query != null || endpoint.fragment != null ||
        endpoint.username.isNotEmpty() || endpoint.password.isNotEmpty()
    ) return null
    val key = apiKey.trim()
    if (key.isEmpty() || key.any { it.isWhitespace() || it == ',' }) return null
    val headers = mergeCustomHeaders(params.customHeaders)
    if (headers["Authorization"] != null || headers["Host"] != null) return null
    val scope = listOf(key) + headers.values("OpenAI-Organization") + listOf("") + headers.values("OpenAI-Project")
    return MessageDigest.getInstance("SHA-256").digest(scope.joinToString("\u0000").encodeToByteArray()).toHexString()
}
