// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/chat-apps-mcp.ts, server/mcp-server-app.ts, server/routes/chat-apps.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.apps

import com.clma.ai.ui.UIMessagePart
import com.clma.app.utils.JsonInstant
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.ClientOptions
import io.modelcontextprotocol.kotlin.sdk.types.*
import kotlin.io.encoding.Base64
import kotlin.uuid.Uuid
import kotlinx.serialization.json.*

internal val MCP_APP_CLIENT_OPTIONS = ClientOptions(
    capabilities = ClientCapabilities(
        extensions = mapOf(
            "io.modelcontextprotocol/ui" to buildJsonObject {
                put("mimeTypes", buildJsonArray { add(JsonPrimitive("text/html;profile=mcp-app")) })
            },
        ),
    ),
)

internal suspend fun Client.callAppTool(name: String, args: JsonObject): CallToolResult =
    callTool(CallToolRequest(CallToolRequestParams(name = name, arguments = args)))

internal suspend fun Client.readAppHtml(uri: String): String {
    val item = readResource(ReadResourceRequest(ReadResourceRequestParams(uri))).contents.firstOrNull {
        it.uri == uri && it.mimeType == "text/html;profile=mcp-app"
    }
    val html = when (item) {
        is TextResourceContents -> item.text
        is BlobResourceContents -> {
            require(item.blob.length <= (MAX_APP_BYTES + 2) / 3 * 4)
            Base64.decode(item.blob).decodeToString()
        }
        else -> error("No MCP app resource")
    }
    require(html.isNotBlank() && html.encodeToByteArray().size <= MAX_APP_BYTES)
    return html
}

internal data class McpAppCard(
    val server: Uuid,
    val tool: String,
    val uri: String,
) {
    fun marker(bot: Uuid, conversation: Uuid, result: CallToolResult): UIMessagePart.Text =
        UIMessagePart.Text("Interactive app available in chat.", buildJsonObject {
            put(MCP_APP_CARD, uri)
            put("bot", bot.toString())
            put("conversation", conversation.toString())
            put("server", server.toString())
            put("tool", tool)
            runCatching { result.appResult().redactedForApp() }.getOrNull()?.let { put("result", it) }
        })

    companion object {
        fun from(metadata: JsonObject): McpAppCard? {
            val server = metadata.string("server")?.let { runCatching { Uuid.parse(it) }.getOrNull() } ?: return null
            return McpAppCard(server, metadata.string("tool") ?: return null, metadata.string(MCP_APP_CARD) ?: return null)
        }
    }
}

internal fun CallToolResult.appResult(): JsonObject {
    // The view receives protocol content and structured data, without server-only metadata.
    val result = JsonInstant.encodeToJsonElement(CallToolResult.serializer(), this).jsonObject
    return JsonObject(result.filterKeys { it in setOf("content", "structuredContent", "isError") }).also {
        require(it.toString().encodeToByteArray().size <= MAX_APP_BYTES)
    }
}

private fun JsonObject.redactedForApp(): JsonObject {
    val secrets = com.clma.app.data.secrets.SecretVaultRegistry.snapshotValues()
    val redacted = com.clma.app.data.secrets.SecretValueRedactor.redact(toString(), secrets)
    return Json.parseToJsonElement(redacted).jsonObject
}
