// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), docs/bot-api.md, server/bot-api.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.local

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.utils.io.readAvailable
import java.io.ByteArrayOutputStream
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal const val BOT_LOCAL_PORT = 18764
private const val MAX_BODY_BYTES = 128 * 1024
internal const val MAX_MESSAGE_CHARS = 20_000

@Serializable
private data class BotApiMessage(val message: String)

@Serializable
internal data class BotApiResult(val status: String, val id: String? = null, val reply: String? = null)

internal fun botLocalApi(runtime: BotLocalRuntime) = embeddedServer(CIO, host = "127.0.0.1", port = BOT_LOCAL_PORT) {
    routing {
        botLocalMcpRoute(runtime)
        route("/v1/bots/{botId}/messages") {
            post {
                val bot = call.parameters["botId"].orEmpty()
                val key = call.bearer()
                if (!runtime.authorized(bot, key)) {
                    call.answer(401, BotApiResult("unauthorized"))
                    return@post
                }
                if (!call.request.contentType().match(ContentType.Application.Json)) {
                    call.answer(415, BotApiResult("expected_json"))
                    return@post
                }
                val body = withTimeoutOrNull(5_000) { call.readBoundedBody() }
                if (body == null || body.isEmpty()) {
                    call.answer(if (body == null) 408 else 413, BotApiResult("invalid_body"))
                    return@post
                }
                val message = try {
                    Json.decodeFromString<BotApiMessage>(body.decodeToString(throwOnInvalidSequence = true)).message
                } catch (_: SerializationException) {
                    ""
                } catch (_: CharacterCodingException) {
                    ""
                }
                if (message.isBlank() || message.length > MAX_MESSAGE_CHARS) {
                    call.answer(400, BotApiResult("invalid_message"))
                    return@post
                }
                val (code, result) = runtime.submit(bot, key, message)
                call.answer(code, result)
            }
            get("/{id}") {
                val bot = call.parameters["botId"].orEmpty()
                val (code, result) = runtime.result(bot, call.bearer(), call.parameters["id"].orEmpty())
                call.answer(code, result)
            }
        }
    }
}

internal fun ApplicationCall.bearer(): String =
    request.headers[HttpHeaders.Authorization].orEmpty().removePrefix("Bearer ")
        .takeIf { request.headers[HttpHeaders.Authorization]?.startsWith("Bearer ") == true && it.length == 43 }
        .orEmpty()

private suspend fun ApplicationCall.answer(code: Int, value: BotApiResult) {
    response.header(HttpHeaders.CacheControl, "no-store")
    response.header("X-Content-Type-Options", "nosniff")
    respondText(Json.encodeToString(value), ContentType.Application.Json, HttpStatusCode.fromValue(code))
}

internal suspend fun ApplicationCall.readBoundedBody(): ByteArray {
    val input = receiveChannel()
    val output = ByteArrayOutputStream()
    val chunk = ByteArray(4096)
    while (true) {
        val read = input.readAvailable(chunk, 0, chunk.size)
        if (read < 0) return output.toByteArray()
        if (output.size() + read > MAX_BODY_BYTES) return ByteArray(0)
        output.write(chunk, 0, read)
    }
}
