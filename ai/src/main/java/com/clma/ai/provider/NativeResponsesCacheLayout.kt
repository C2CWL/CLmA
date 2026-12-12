package com.clma.ai.provider

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val responsesModelVersion = Regex("""^gpt-(\d+)\.(\d+)(?:[-.].*)?$""", RegexOption.IGNORE_CASE)
private val conflictingWireFields = setOf("model", "input", "instructions", "previous_response_id", "conversation", "context_management")

/** GPT-6.2+ on the native OpenAI API treats top-level instructions as turn-scoped. */
fun supportsNativeResponsesCacheLayout(
    provider: ProviderSetting,
    modelId: String,
    customBody: List<CustomBody> = emptyList(),
): Boolean {
    if (provider !is ProviderSetting.OpenAI || !provider.useResponseApi) return false
    val endpoint = provider.baseUrl.toHttpUrlOrNull() ?: return false
    if (!endpoint.isHttps || customBody.any { it.key in conflictingWireFields }) return false
    // A relay can opt in explicitly when it forwards the Responses wire format unchanged
    // to a GPT-6.2+ backend; never infer this from the host or model name alone.
    if (!provider.nativeResponsesCacheLayout &&
        (endpoint.port != 443 || endpoint.host != "api.openai.com" ||
            endpoint.encodedPath.trimEnd('/') != "/v1")
    ) return false
    val version = responsesModelVersion.matchEntire(modelId) ?: return false
    val major = version.groupValues[1].toIntOrNull() ?: return false
    val minor = version.groupValues[2].toIntOrNull() ?: return false
    return major > 6 || (major == 6 && minor >= 2)
}
