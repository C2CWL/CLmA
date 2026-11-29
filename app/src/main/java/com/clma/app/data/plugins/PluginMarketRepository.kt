package com.clma.app.data.plugins

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

private const val MARKET_PAGE_SIZE = 50
private const val GITHUB_RELEASE_LOOKUPS = 8

data class PluginMarketEntry(
    val key: String,
    val sourceKey: String,
    val sourceLabel: String,
    val type: String,
    val id: String,
    val name: String,
    val description: String,
    val version: String?,
    val verified: Boolean,
    val publisher: String?,
    val repoUrl: String?,
    val tags: List<String>,
    val coordinate: String,
    val packageKind: PluginPackageKind,
    val installability: PluginInstallability,
    val installCommand: String?,
    val downloadUrl: String? = null,
    val assetName: String? = null,
    val assetSize: Long? = null,
    val downloadSha256: String? = null,
)

data class PluginMarketSourceError(
    val source: String,
    val message: String,
)

data class PluginMarketLoadResult(
    val items: List<PluginMarketEntry>,
    val errors: List<PluginMarketSourceError> = emptyList(),
)

interface PluginMarketSourceAdapter {
    val key: String
    val label: String
    suspend fun load(query: String): List<PluginMarketEntry>
}

class PluginMarketRepository(
    private val adapters: List<PluginMarketSourceAdapter>,
) {
    suspend fun load(query: String = ""): PluginMarketLoadResult = withContext(Dispatchers.IO) {
        val results = adapters.map { adapter ->
            adapter.key to runCatching { adapter.load(query) }
        }
        val items = results.asSequence()
            .mapNotNull { (_, result) -> result.getOrNull() }
            .flatten()
            .sortedWith(
                compareByDescending<PluginMarketEntry> { it.installability == PluginInstallability.DIRECT_APK }
                    .thenByDescending { it.verified }
                    .thenBy { it.sourceLabel }
                    .thenBy { it.name.lowercase() },
            )
            .distinctBy { it.key }
            .take(MARKET_PAGE_SIZE)
            .toList()
        val errors = results.mapNotNull { (key, result) ->
            result.exceptionOrNull()?.let { error ->
                PluginMarketSourceError(key, error.message ?: "unknown error")
            }
        }
        PluginMarketLoadResult(items = items, errors = errors)
    }
}

/**
 * Finds CLmA plugin repositories through GitHub topic `clma-plugin`.
 *
 * For the first results the adapter also checks the latest GitHub release for
 * a native APK asset. Only those entries become directly installable; all
 * other repositories remain source-discovery entries.
 */
class GitHubTopicMarketSourceAdapter(
    private val client: OkHttpClient,
) : PluginMarketSourceAdapter {
    override val key: String = "github-topic"
    override val label: String = "GitHub topic:clma-plugin"

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Serializable
    private data class GitHubSearchEnvelope(
        val items: List<GitHubRepositoryItem> = emptyList(),
    )

    @Serializable
    private data class GitHubRepositoryItem(
        @SerialName("full_name") val fullName: String = "",
        @SerialName("html_url") val htmlUrl: String = "",
        val description: String? = null,
        val topics: List<String> = emptyList(),
        val owner: GitHubOwner? = null,
    )

    @Serializable
    private data class GitHubOwner(
        val login: String? = null,
    )

    @Serializable
    private data class GitHubRelease(
        @SerialName("tag_name") val tagName: String? = null,
        val assets: List<GitHubReleaseAsset> = emptyList(),
    )

    @Serializable
    private data class GitHubReleaseAsset(
        val name: String = "",
        @SerialName("browser_download_url") val browserDownloadUrl: String = "",
        val size: Long = 0L,
        val digest: String? = null,
    )

    override suspend fun load(query: String): List<PluginMarketEntry> {
        val term = buildString {
            append("topic:clma-plugin")
            val trimmed = query.trim()
            if (trimmed.isNotBlank()) append(' ').append(trimmed)
        }
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("api.github.com")
            .addPathSegments("search/repositories")
            .addQueryParameter("q", term)
            .addQueryParameter("per_page", MARKET_PAGE_SIZE.toString())
            .addQueryParameter("sort", "updated")
            .build()
        val envelope = client.newCall(githubRequest(url)).execute().use { response ->
            if (!response.isSuccessful) error("GitHub topic request failed: HTTP ${response.code}")
            val body = response.body?.string().orEmpty()
            runCatching { json.decodeFromString<GitHubSearchEnvelope>(body) }
                .getOrElse { error("Invalid GitHub response: ${it.message ?: "unknown error"}") }
        }
        return envelope.items
            .asSequence()
            .filter { it.fullName.isNotBlank() }
            .mapIndexed { index, repo ->
                val release = if (index < GITHUB_RELEASE_LOOKUPS) runCatching { latestRelease(repo.fullName) }.getOrNull() else null
                repo.toEntries(release)
            }
            .flatMap { it.asSequence() }
            .distinctBy { it.key }
            .take(MARKET_PAGE_SIZE)
            .toList()
    }

    private fun latestRelease(fullName: String): GitHubRelease? {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("api.github.com")
            .addPathSegments("repos/$fullName/releases/latest")
            .build()
        return client.newCall(githubRequest(url)).execute().use { response ->
            if (!response.isSuccessful) return null
            runCatching { json.decodeFromString<GitHubRelease>(response.body?.string().orEmpty()) }.getOrNull()
        }
    }

    private fun githubRequest(url: HttpUrl): Request = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "CLmA Plugin Market")
        .get()
        .build()

    private fun GitHubRepositoryItem.toEntries(release: GitHubRelease?): List<PluginMarketEntry> {
        val apkAssets = release?.assets.orEmpty().filter {
            it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
        }
        return if (apkAssets.isEmpty()) listOf(toEntry(null, release)) else apkAssets.map { toEntry(it, release) }
    }

    private fun GitHubRepositoryItem.toEntry(asset: GitHubReleaseAsset?, release: GitHubRelease?): PluginMarketEntry {
        val name = fullName.substringAfter('/').ifBlank { fullName }
        val directlyInstallable = asset != null
        val haystack = listOf(name, description.orEmpty())
            .plus(topics)
            .joinToString(" ")
            .lowercase()
        val words = haystack.split(Regex("[^a-z0-9+#_-]+"))
            .filter { it.isNotBlank() }
            .toSet()
        val jsRuntime = asset == null && (
            words.any { it in setOf("js", "javascript", "typescript", "node", "nodejs", "clma-js") } ||
                haystack.contains("typescript") ||
                haystack.contains("javascript")
            )
        return PluginMarketEntry(
            key = "github-topic:$fullName:${asset?.name ?: "source"}",
            sourceKey = "github-topic",
            sourceLabel = "GitHub topic:clma-plugin",
            type = when {
                directlyInstallable -> "clma-plugin-apk"
                jsRuntime -> "clma-plugin-js"
                else -> "clma-plugin-repository"
            },
            id = if (asset != null) "$fullName#${asset.name}" else fullName,
            name = if (asset != null) asset.name.removeSuffix(".apk") else name,
            description = if (asset != null) listOf(description.orEmpty(), "APK asset: ${asset.name}").filter { it.isNotBlank() }.joinToString(" — ") else description.orEmpty(),
            version = release?.tagName?.takeIf { it.isNotBlank() },
            verified = false,
            publisher = owner?.login?.takeIf { it.isNotBlank() }
                ?: fullName.substringBefore('/').takeIf { it.isNotBlank() },
            repoUrl = htmlUrl.takeIf { it.isNotBlank() } ?: "https://github.com/$fullName",
            tags = topics,
            coordinate = fullName,
            packageKind = when {
                directlyInstallable -> PluginPackageKind.NATIVE_APK
                jsRuntime -> PluginPackageKind.JS_TS_PACKAGE
                else -> PluginPackageKind.GITHUB_SOURCE
            },
            installability = when {
                directlyInstallable -> PluginInstallability.DIRECT_APK
                jsRuntime -> PluginInstallability.RUNTIME_ADAPTER_REQUIRED
                else -> PluginInstallability.SOURCE_ONLY
            },
            installCommand = null,
            downloadUrl = asset?.browserDownloadUrl?.takeIf { it.isNotBlank() },
            assetName = asset?.name?.takeIf { it.isNotBlank() },
            assetSize = asset?.size?.takeIf { it > 0L },
            downloadSha256 = asset?.digest
                ?.removePrefix("sha256:")
                ?.takeIf { it.matches(Regex("[A-Fa-f0-9]{64}")) },
        )
    }
}
