package com.clma.app.data.botmode.local

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BotLocalMcpProtocolTest {
    @Test fun initializationNegotiatesVersionAndAdvertisesTools() = runBlocking {
        val response = request("""{"jsonrpc":"2.0","id":3,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}""")
        assertEquals(JsonPrimitive(3), response?.get("id"))
        assertEquals(JsonPrimitive("2025-06-18"), response?.get("result")?.jsonObject?.get("protocolVersion"))
        val tools = request("""{"jsonrpc":"2.0","id":4,"method":"tools/list"}""")
            ?.get("result")?.jsonObject?.get("tools")?.jsonArray.orEmpty()
        assertEquals(
            setOf("bot_list", "send_bot_message", "get_bot_run", "list_bot_conversations").map(::JsonPrimitive).toSet(),
            tools.map { it.jsonObject["name"] }.toSet(),
        )
    }

    @Test fun notificationsDoNotDispatchTools() = runBlocking {
        assertNull(request("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
        assertNull(request("""{"jsonrpc":"2.0","method":"tools/call","params":{"name":"send_bot_message"}}"""))
    }

    @Test fun toolOutputIsEncodedAsTextAndErrorsDoNotLeakExceptionDetails() = runBlocking {
        val response = localMcpReply(
            """{"jsonrpc":"2.0","id":"a","method":"tools/call","params":{"name":"get_bot_run","arguments":{"runId":"abc"}}}""".encodeToByteArray(),
        ) { name, args ->
            assertEquals("get_bot_run", name)
            assertEquals(JsonPrimitive("abc"), args["runId"])
            buildJsonObject { put("status", "awaiting_approval") }
        }
        val block = response?.get("result")?.jsonObject?.get("content")?.jsonArray?.single()?.jsonObject
        assertEquals(JsonPrimitive("text"), block?.get("type"))
        assertEquals(
            JsonPrimitive("""{"status":"awaiting_approval"}"""),
            block?.get("text"),
        )

        val failure = localMcpReply(
            """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"bot_list"}}""".encodeToByteArray(),
        ) { _, _ -> error("private details") }
        val result = failure?.get("result")?.jsonObject
        assertEquals(JsonPrimitive(true), result?.get("isError"))
        assertEquals(JsonPrimitive("internal_error"), result?.get("content")?.jsonArray?.single()?.jsonObject?.get("text"))
    }

    @Test fun malformedRequestsAndUnknownMethodsReturnRpcErrors() = runBlocking {
        val cases = listOf(
            "{" to -32700,
            "[]" to -32600,
            """{"jsonrpc":"2.0","id":true,"method":"ping"}""" to -32600,
            """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":[]}""" to -32602,
            """{"jsonrpc":"2.0","id":1,"method":"bogus"}""" to -32601,
        )
        for ((body, code) in cases) {
            val error = request(body)
            assertEquals(JsonPrimitive(code), error?.get("error")?.jsonObject?.get("code"))
        }
        assertEquals(JsonNull, request("{")?.get("id"))
    }

    private suspend fun request(body: String) = localMcpReply(body.encodeToByteArray()) { _, _ ->
        throw AssertionError("Unexpected tool dispatch")
    }
}
