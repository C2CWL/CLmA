package com.clma.app.data.plugins

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class CuratedCatalog(
    val schema: String = "clma-catalog-v1",
    val entries: List<CuratedCatalogEntry> = emptyList(),
)

@Serializable
private data class CuratedCatalogEntry(
    val id: String,
    val type: String,
    val name: String,
    val description: String = "",
    val version: String? = null,
    val publisher: String? = null,
    @Suppress("unused") val repoUrl: String? = null,
    val endpoint: String,
    val transport: String = "streamable_http",
    val tags: List<String> = emptyList(),
)

/**
 * Read-only adapter for the bundled CLmA compatible-source catalog.
 *
 * Entries are curated metadata only. No third-party code is downloaded or executed
 * by this adapter; MCP entries are registered by the settings UI after explicit
 * user confirmation.
 */
class CuratedRegistrySourceAdapter(
    private val context: Context,
    private val json: Json,
) : PluginMarketSourceAdapter {
    override val key: String = "clma-catalog"
    override val label: String = "CLmA 兼容源"

    override suspend fun load(query: String): List<PluginMarketEntry> {
        val catalog = runCatching {
            context.assets.open("clma-compatible-catalog.json").bufferedReader().use { it.readText() }
        }.getOrNull()?.let { raw ->
            runCatching { json.decodeFromString<CuratedCatalog>(raw) }.getOrNull()
        } ?: return emptyList()

        val needle = query.trim().lowercase()
        return catalog.entries
            .asSequence()
            .filter { entry -> entry.id.isNotBlank() && entry.endpoint.isNotBlank() }
            .filter { entry ->
                needle.isBlank() || listOf(entry.id, entry.name, entry.description)
                    .plus(entry.tags).joinToString(" ").lowercase().contains(needle)
            }
            .map { entry ->
                PluginMarketEntry(
                    key = "$key:${entry.id}",
                    sourceKey = key,
                    sourceLabel = label,
                    type = entry.type,
                    id = entry.id,
                    name = entry.name,
                    description = entry.description,
                    version = entry.version,
                    verified = false,
                    publisher = entry.publisher,
                    repoUrl = entry.repoUrl,
                    tags = entry.tags,
                    coordinate = entry.id,
                    packageKind = PluginPackageKind.MCP_SERVER,
                    installability = PluginInstallability.REGISTER_MCP,
                    installCommand = null,
                    mcpEndpoint = entry.endpoint,
                    mcpTransport = entry.transport,
                )
            }
            .toList()
    }
}
