// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/routes/own-mcp-http.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.local

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.contentType
import io.ktor.server.request.httpMethod
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.InitializeResult
import io.modelcontextprotocol.kotlin.sdk.types.LATEST_PROTOCOL_VERSION
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsResult
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import java.nio.charset.CharacterCodingException
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

private const val MCP_PATH = "/mcp"
private const val MCP_AUTHORITY = "127.0.0.1:$BOT_LOCAL_PORT"
internal const val BOT_LOCAL_MCP_URL = "http://$MCP_AUTHORITY$MCP_PATH"

private val protocolVersions = setOf("2025-03-26", "2025-06-18", LATEST_PROTOCOL_VERSION)

internal fun Route.botLocalMcpRoute(runtime: BotLocalRuntime) {
    val slots = Semaphore(16)
    route(MCP_PATH) {
        handle {
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.response.header("X-Content-Type-Options", "nosniff")
            val headers = call.request.headers
            val origins = headers.getAll(HttpHeaders.Origin)
            if (headers.getAll(HttpHeaders.Host) != listOf(MCP_AUTHORITY) ||
                (origins != null && origins != listOf("http://$MCP_AUTHORITY"))
            ) {
                call.respond(HttpStatusCode.Forbidden)
                return@handle
            }
            if (runtime.mcpToken.value == null) {
                call.respond(HttpStatusCode.NotFound)
                return@handle
            }
            val token = call.bearer()
            if (headers.getAll(HttpHeaders.Authorization)?.size != 1 || !runtime.mcpAuthorized(token)) {
                call.response.header(HttpHeaders.WWWAuthenticate, "Bearer")
                call.respond(HttpStatusCode.Unauthorized)
                return@handle
            }
            if (headers["MCP-Protocol-Version"]?.let { it !in protocolVersions } == true) {
                call.respond(HttpStatusCode.BadRequest)
                return@handle
            }
            if (call.request.httpMethod != HttpMethod.Post) {
                call.response.header(HttpHeaders.Allow, "POST")
                call.respond(HttpStatusCode.MethodNotAllowed)
                return@handle
            }
            if (!call.request.contentType().match(ContentType.Application.Json)) {
                call.respond(HttpStatusCode.UnsupportedMediaType)
                return@handle
            }
            if (!slots.tryAcquire()) {
                call.respond(HttpStatusCode.TooManyRequests)
                return@handle
            }
            try {
                val body = withTimeoutOrNull(5_000) { call.readBoundedBody() }
                if (body == null || body.isEmpty()) {
                    call.respond(if (body == null) HttpStatusCode.RequestTimeout else HttpStatusCode.PayloadTooLarge)
                    return@handle
                }
                val reply = localMcpReply(body, onOperation = runtime.mcp::recordConnection) { name, args ->
                    requireMcp(runtime.mcpAuthorized(token), "unauthorized")
                    when (name) {
                        "bot_list" -> runtime.mcp.bots()
                        "list_bot_conversations" -> runtime.mcp.recent(args.uuid("botId"))
                        "get_bot_run" -> runtime.mcp.result(args.uuid("runId"))
                        "send_bot_message" -> {
                            val message = args.text("message").orEmpty()
                            requireMcp(message.isNotBlank() && message.length <= MAX_MESSAGE_CHARS, "invalid_message")
                            val conversation = if ("conversationId" in args) args.uuid("conversationId") else null
                            runtime.mcp.submit(token, args.uuid("botId"), conversation, message)
                        }
                        else -> throw LocalMcpError("unknown_tool")
                    }
                }
                if (!runtime.mcpAuthorized(token)) {
                    call.respond(HttpStatusCode.Unauthorized)
                } else if (reply == null) {
                    call.respond(HttpStatusCode.Accepted)
                } else {
                    call.respondText(reply.toString(), ContentType.Application.Json)
                }
            } finally {
                slots.release()
            }
        }
    }
}

internal suspend fun localMcpReply(
    body: ByteArray,
    onOperation: (String) -> Unit = {},
    callTool: suspend (String, JsonObject) -> JsonObject,
): JsonObject? {
    val request = try {
        Json.parseToJsonElement(body.decodeToString(throwOnInvalidSequence = true))
    } catch (_: SerializationException) {
        return rpcError(JsonNull, -32700, "Parse error")
    } catch (_: CharacterCodingException) {
        return rpcError(JsonNull, -32700, "Parse error")
    }
    val frame = request as? JsonObject
    val method = frame?.text("method")
    val id = frame?.get("id")
    if (frame?.text("jsonrpc") != "2.0" || method == null ||
        (id != null && (id !is JsonPrimitive || id == JsonNull || (!id.isString && id.longOrNull == null)))
    ) {
        return rpcError(JsonNull, -32600, "Invalid Request")
    }
    // This server never initiates requests. Notifications do not invoke tools.
    if (id == null) return null

    val params = frame["params"] as? JsonObject
    if ("params" in frame && params == null) return rpcError(id, -32602, "Invalid params")
    val result: JsonElement = when (method) {
        "initialize" -> {
            val version = params?.text("protocolVersion") ?: return rpcError(id, -32602, "Invalid params")
            onOperation("initialize")
            McpJson.encodeToJsonElement(
                InitializeResult.serializer(),
                InitializeResult(
                    protocolVersion = version.takeIf { it in protocolVersions } ?: LATEST_PROTOCOL_VERSION,
                    capabilities = ServerCapabilities(tools = ServerCapabilities.Tools()),
                    serverInfo = Implementation(name = "CLmA", version = "1"),
                ),
            )
        }
        "ping" -> JsonObject(emptyMap())
        "tools/list" -> {
            onOperation("tools/list")
            McpJson.encodeToJsonElement(ListToolsResult.serializer(), ListToolsResult(localMcpTools))
        }
        "tools/call" -> {
            val name = params?.text("name") ?: return rpcError(id, -32602, "Invalid params")
            val arguments = params["arguments"]?.let {
                it as? JsonObject ?: return rpcError(id, -32602, "Invalid params")
            } ?: JsonObject(emptyMap())
            val toolResult = try {
                requireMcp(localMcpTools.any { it.name == name }, "unknown_tool")
                onOperation(name)
                val output = callTool(name, arguments)
                CallToolResult(content = listOf(TextContent(output.toString())))
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                CallToolResult(
                    content = listOf(TextContent((error as? LocalMcpError)?.code ?: "internal_error")),
                    isError = true,
                )
            }
            McpJson.encodeToJsonElement(CallToolResult.serializer(), toolResult)
        }
        else -> return rpcError(id, -32601, "Method not found")
    }
    return rpcResponse(id, "result", result)
}

private fun rpcResponse(id: JsonElement, field: String, value: JsonElement) = buildJsonObject {
    put("jsonrpc", "2.0")
    put("id", id)
    put(field, value)
}

private fun rpcError(id: JsonElement, code: Int, message: String) = rpcResponse(id, "error", buildJsonObject {
    put("code", code)
    put("message", message)
})

private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.uuid(key: String): Uuid =
    text(key)?.let { runCatching { Uuid.parse(it) }.getOrNull() } ?: throw LocalMcpError("invalid_$key")

private fun schema(vararg required: String, optional: List<String> = emptyList()) = ToolSchema(
    properties = buildJsonObject {
        (required.toList() + optional).forEach { put(it, buildJsonObject { put("type", "string") }) }
    },
    required = required.toList(),
)

private val localMcpTools = listOf(
    Tool(name = "bot_list", description = "List Bots in the Bot library.", inputSchema = schema()),
    Tool(
        name = "send_bot_message",
        description = "Send a message to a Bot. Omit conversationId to start a conversation. Returns a run ID.",
        inputSchema = schema("botId", "message", optional = listOf("conversationId")),
    ),
    Tool(
        name = "get_bot_run",
        description = "Read a run's status and reply. An awaiting_approval run needs a decision in CLmA.",
        inputSchema = schema("runId"),
    ),
    Tool(
        name = "list_bot_conversations",
        description = "List a Bot's recent conversations.",
        inputSchema = schema("botId"),
    ),
)
