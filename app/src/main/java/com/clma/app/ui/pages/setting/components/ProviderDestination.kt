package com.clma.app.ui.pages.setting.components

import com.clma.ai.provider.BalanceOption
import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderSetting
import com.clma.app.data.datastore.DEFAULT_PROVIDERS
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.reflect.KClass

/** Full base path, not just host: relay tenants can share a host. */
internal fun canonicalProviderBase(input: String): HttpUrl? =
    input.trim().toHttpUrlOrNull()
        ?.takeIf { it.encodedUsername.isEmpty() && it.encodedPassword.isEmpty() && it.query == null && it.fragment == null }
        ?.let { it.newBuilder().encodedPath(it.encodedPath.trimEnd('/').ifEmpty { "/" }).build() }

// A GPT model name alone does not mean a compatible gateway supports Responses.
internal fun prefersResponses(baseUrl: String): Boolean {
    val url = canonicalProviderBase(baseUrl) ?: return false
    val path = url.encodedPath
    return (url.isHttps && url.host == "api.openai.com" && url.port == 443 && path == "/v1") ||
        path.endsWith("/codex/v1") || path.endsWith("/backend-api/codex")
}

// Only for the Add dialog. Never infer a new protocol on load, import, or edit.
internal fun ProviderSetting.withNewProviderProtocol(choice: Boolean?): ProviderSetting =
    if (this is ProviderSetting.OpenAI) copy(useResponseApi = choice ?: prefersResponses(baseUrl)) else this

internal fun ProviderSetting.baseAddress(): String? = when (this) {
    is ProviderSetting.OpenAI -> baseUrl
    is ProviderSetting.Claude -> baseUrl
    is ProviderSetting.Google -> baseUrl.takeUnless { vertexAI }
    else -> null
}

internal fun ProviderSetting.credentialDestinationChanged(next: ProviderSetting): Boolean {
    if (this is ProviderSetting.Google && next is ProviderSetting.Google && (vertexAI || next.vertexAI)) {
        return vertexAI != next.vertexAI || useServiceAccount != next.useServiceAccount ||
            location != next.location || projectId != next.projectId
    }
    val previousBase = baseAddress()
    val nextBase = next.baseAddress()
    if (previousBase == nextBase && this::class == next::class) return false
    val previousCanonical = previousBase?.let(::canonicalProviderBase)
    return previousCanonical == null || previousCanonical != nextBase?.let(::canonicalProviderBase)
}

internal fun ProviderSetting.retargetCredentials(next: ProviderSetting): ProviderSetting {
    if (!credentialDestinationChanged(next)) return next
    val isolated = next.copyProvider(
        customHeaders = emptyList(),
        balanceOption = BalanceOption(),
        models = next.models.map { it.copy(customHeaders = emptyList(), customBodies = emptyList()) },
    )
    return when (isolated) {
        is ProviderSetting.OpenAI -> isolated.copy(apiKey = "")
        is ProviderSetting.Claude -> isolated.copy(apiKey = "")
        is ProviderSetting.Google -> isolated.copy(apiKey = "", privateKey = "", serviceAccountEmail = "")
        else -> isolated
    }
}

internal fun ProviderSetting.withBaseAddress(base: String): ProviderSetting = retargetCredentials(
    when (this) {
        is ProviderSetting.OpenAI -> copy(baseUrl = base)
        is ProviderSetting.Claude -> copy(baseUrl = base)
        is ProviderSetting.Google -> copy(baseUrl = base)
        else -> this
    }
)

internal fun sameCatalogInputs(previous: ProviderSetting, current: ProviderSetting): Boolean =
    !previous.credentialDestinationChanged(current) && when {
        previous is ProviderSetting.OpenAI && current is ProviderSetting.OpenAI ->
            previous.apiKey == current.apiKey && previous.customHeaders == current.customHeaders
        previous is ProviderSetting.Claude && current is ProviderSetting.Claude ->
            previous.apiKey == current.apiKey && previous.customHeaders == current.customHeaders
        previous is ProviderSetting.Google && current is ProviderSetting.Google ->
            previous.apiKey == current.apiKey && previous.customHeaders == current.customHeaders &&
                previous.privateKey == current.privateKey && previous.serviceAccountEmail == current.serviceAccountEmail
        else -> previous::class == current::class
    }

fun ProviderSetting.convertTo(type: KClass<out ProviderSetting>): ProviderSetting {
    if (this::class == type) return this

    val apiKey = when (this) {
        is ProviderSetting.OpenAI -> this.apiKey
        is ProviderSetting.Google -> this.apiKey
        is ProviderSetting.Claude -> this.apiKey
        is ProviderSetting.LlamaCppLocal -> "" // on-device, no API key
        is ProviderSetting.Codex -> "" // OAuth, no API key
        is ProviderSetting.Grok -> "" // OAuth, no API key
        is ProviderSetting.GeminiOAuth -> "" // OAuth, no API key
    }
    val sourceBaseUrl = when (this) {
        is ProviderSetting.OpenAI -> this.baseUrl
        is ProviderSetting.Google -> this.baseUrl
        is ProviderSetting.Claude -> this.baseUrl
        is ProviderSetting.LlamaCppLocal -> "" // on-device, no base URL
        is ProviderSetting.Codex -> "" // OAuth, no base URL
        is ProviderSetting.Grok -> "" // OAuth, no base URL
        is ProviderSetting.GeminiOAuth -> "" // OAuth, no base URL
    }
    val targetDefaultBaseUrl = when (type) {
        ProviderSetting.OpenAI::class -> ProviderSetting.OpenAI().baseUrl
        ProviderSetting.Google::class -> ProviderSetting.Google().baseUrl
        ProviderSetting.Claude::class -> ProviderSetting.Claude().baseUrl
        else -> error("Unsupported provider type: $type")
    }
    val convertedBaseUrl = sourceBaseUrl.convertToTargetBaseUrl(targetDefaultBaseUrl)

    return retargetCredentials(when (type) {
        ProviderSetting.OpenAI::class -> ProviderSetting.OpenAI(
            id = this.id, enabled = this.enabled, name = this.name, models = this.models,
            balanceOption = this.balanceOption, customHeaders = this.customHeaders, builtIn = this.builtIn,
            description = this.description, shortDescription = this.shortDescription,
            apiKey = apiKey, baseUrl = convertedBaseUrl
        )
        ProviderSetting.Google::class -> ProviderSetting.Google(
            id = this.id, enabled = this.enabled, name = this.name, models = this.models,
            balanceOption = this.balanceOption, customHeaders = this.customHeaders, builtIn = this.builtIn,
            description = this.description, shortDescription = this.shortDescription,
            apiKey = apiKey, baseUrl = convertedBaseUrl
        )
        ProviderSetting.Claude::class -> ProviderSetting.Claude(
            id = this.id, enabled = this.enabled, name = this.name, models = this.models,
            balanceOption = this.balanceOption, customHeaders = this.customHeaders, builtIn = this.builtIn,
            description = this.description, shortDescription = this.shortDescription,
            apiKey = apiKey, baseUrl = convertedBaseUrl
        )

        else -> error("Unsupported provider type: $type")
    })
}

internal fun ProviderSetting.defaultBaseUrlForReset(): String {
    val defaultProvider = DEFAULT_PROVIDERS.find { it.id == id }
    if (defaultProvider != null) {
        when (this) {
            is ProviderSetting.OpenAI -> if (defaultProvider is ProviderSetting.OpenAI) return defaultProvider.baseUrl
            is ProviderSetting.Google -> if (defaultProvider is ProviderSetting.Google) return defaultProvider.baseUrl
            is ProviderSetting.Claude -> if (defaultProvider is ProviderSetting.Claude) return defaultProvider.baseUrl
            is ProviderSetting.LlamaCppLocal -> return "" // on-device, no base URL
            is ProviderSetting.Codex -> return "" // OAuth, no base URL
            is ProviderSetting.Grok -> return "" // OAuth, no base URL
            is ProviderSetting.GeminiOAuth -> return "" // OAuth, no base URL
        }
    }
    return when (this) {
        is ProviderSetting.OpenAI -> ProviderSetting.OpenAI().baseUrl
        is ProviderSetting.Google -> ProviderSetting.Google().baseUrl
        is ProviderSetting.Claude -> ProviderSetting.Claude().baseUrl
        is ProviderSetting.LlamaCppLocal -> ""
        is ProviderSetting.Codex -> ""
        is ProviderSetting.Grok -> ""
        is ProviderSetting.GeminiOAuth -> ""
    }
}

internal fun ProviderSetting.resetBaseUrlToDefault(): ProviderSetting {
    return withBaseAddress(defaultBaseUrlForReset())
}

internal fun ProviderSetting.isUsingDefaultBaseUrl(): Boolean {
    val address = baseAddress() ?: return true
    val base = canonicalProviderBase(address)
    return if (base == null) address == defaultBaseUrlForReset() else base == canonicalProviderBase(defaultBaseUrlForReset())
}

private fun String.convertToTargetBaseUrl(targetDefaultBaseUrl: String): String {
    val sourceUrl = this.toHttpUrlOrNull() ?: return this
    val sourceHost = sourceUrl.host.lowercase()
    if (sourceHost in OFFICIAL_PROVIDER_HOSTS) return targetDefaultBaseUrl
    val targetUrl = targetDefaultBaseUrl.toHttpUrlOrNull() ?: return this
    val convertedPath = sourceUrl.encodedPath.convertToTargetPath(targetUrl.encodedPath)
    return sourceUrl.newBuilder().encodedPath(convertedPath).build().toString()
}

private fun String.convertToTargetPath(targetPath: String): String {
    val source = this.normalizePath()
    val target = targetPath.normalizePath()
    val replaced = when {
        source.lowercase().endsWith(V1_BETA_SUFFIX) -> source.dropLast(V1_BETA_SUFFIX.length) + target
        source.lowercase().endsWith(V1_SUFFIX) -> source.dropLast(V1_SUFFIX.length) + target
        source.isBlank() -> target
        else -> source + target
    }
    return replaced.normalizePath()
}

private fun String.normalizePath(): String {
    val value = this.trim()
    if (value.isEmpty() || value == "/") return ""
    val path = if (value.startsWith("/")) value else "/$value"
    return path.trimEnd('/')
}


private const val OPENAI_OFFICIAL_HOST = "api.openai.com"
private const val GOOGLE_OFFICIAL_HOST = "generativelanguage.googleapis.com"
private const val CLAUDE_OFFICIAL_HOST = "api.anthropic.com"
private const val V1_SUFFIX = "/v1"
private const val V1_BETA_SUFFIX = "/v1beta"
private val OFFICIAL_PROVIDER_HOSTS = setOf(
    OPENAI_OFFICIAL_HOST,
    GOOGLE_OFFICIAL_HOST,
    CLAUDE_OFFICIAL_HOST
)

internal data class ProviderCatalogSnapshot(
    private val successful: Pair<ProviderSetting, List<Model>>? = null,
    private val failed: ProviderSetting? = null,
) {
    fun modelsFor(current: ProviderSetting): List<Model> =
        successful?.takeIf { sameCatalogInputs(it.first, current) }?.second.orEmpty()

    fun failedFor(current: ProviderSetting): Boolean =
        failed?.let { sameCatalogInputs(it, current) } == true

    fun start(): ProviderCatalogSnapshot = copy(failed = null)
    fun success(target: ProviderSetting, models: List<Model>): ProviderCatalogSnapshot =
        ProviderCatalogSnapshot(target to models.sortedBy { it.modelId })
    fun failure(target: ProviderSetting): ProviderCatalogSnapshot = copy(failed = target)
}
