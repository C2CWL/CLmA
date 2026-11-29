// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/host/mcp-chat.ts, server/host/mcp-requests.ts, server/drivers/chat-mcp-tools.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.apps

import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.mcp.McpTool
import com.clma.app.data.ai.mcp.mergeTools
import io.ktor.client.HttpClient
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StreamableHttpClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsRequest
import io.modelcontextprotocol.kotlin.sdk.types.PaginatedRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

internal class ConversationMcp(private val http: HttpClient) {
    private data class Mount(
        val bot: Uuid,
        val id: Uuid,
        val name: String,
        val url: String,
        val client: Client,
        val tools: List<McpTool>,
    )

    private val mounts = ConcurrentHashMap<Uuid, Mount>()

    fun tools(bot: Uuid, conversation: Uuid): List<Triple<Uuid, String, McpTool>> =
        mounts[conversation]?.takeIf { it.bot == bot }?.let { mount ->
            mount.tools.map { Triple(mount.id, mount.name, it) }
        }.orEmpty()

    fun client(bot: Uuid, conversation: Uuid, server: Uuid): Client? =
        mounts[conversation]?.takeIf { it.bot == bot && it.id == server }?.client

    fun clear(conversation: Uuid, scope: CoroutineScope) {
        val mount = mounts.remove(conversation) ?: return
        scope.launch { close(mount.client) }
    }

    private suspend fun close(client: Client) {
        withContext(NonCancellable) { runCatching { withTimeout(5_000) { client.close() } } }
    }

    fun tool(bot: Uuid, conversation: Uuid, eligible: () -> Boolean) = appTool(
        MOUNT_CHAT_MCP,
        "Request approval to connect an HTTPS Streamable HTTP MCP server for this conversation. " +
            "A new mount replaces the previous temporary server. Its tools become available on the next turn.",
        mapOf(
            "name" to ("string" to "Server name, ASCII letters and digits only"),
            "url" to ("string" to "HTTPS MCP endpoint, without credentials"),
        ),
        listOf("name", "url"),
        needsApproval = true,
    ) { args ->
        check(eligible())
        val name = args.string("name").orEmpty()
        require(name.matches(Regex("[A-Za-z0-9]{1,32}"))) { "Invalid server name" }
        val url = args.string("url")?.takeIf { it.length <= 2048 }?.toHttpUrlOrNull()
        require(url != null && url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
            url.fragment == null) { "Use an HTTPS endpoint without credentials or fragments" }
        val mounted = mounts[conversation]
        if (mounted?.bot == bot && mounted.name == name && mounted.url == url.toString()) {
            return@appTool listOf(UIMessagePart.Text("This server is already mounted."))
        }
        val client = Client(clientInfo = Implementation(name = "CLmA", version = "1.0"), options = MCP_APP_CLIENT_OPTIONS)
        var adopted = false
        try {
            val tools = withTimeout(25_000) {
                client.connect(StreamableHttpClientTransport(url = url.toString(), client = http))
                val cursors = mutableSetOf<String>()
                val entries = mutableListOf<Tool>()
                var page = client.listTools()
                entries.addAll(page.tools)
                while (true) {
                    val cursor = page.nextCursor ?: break
                    check(cursors.add(cursor)) { "MCP server repeated a tools cursor" }
                    page = client.listTools(ListToolsRequest(PaginatedRequestParams(cursor = cursor)))
                    entries.addAll(page.tools)
                }
                mergeTools(emptyList(), entries.distinctBy { it.name })
            }
            var previous: Mount? = null
            mounts.compute(conversation) { _, existing ->
                check(eligible())
                previous = existing
                Mount(bot, Uuid.random(), name, url.toString(), client, tools)
            }
            adopted = true
            previous?.let { close(it.client) }
            listOf(UIMessagePart.Text("Mounted $name in this conversation. Its tools are available on the next turn."))
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            listOf(UIMessagePart.Text("The MCP connection timed out."))
        } finally {
            if (!adopted) close(client)
        }
    }
}
