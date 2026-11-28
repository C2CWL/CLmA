// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/host/self-threads.ts, server/drivers/agents-list-threads-tool.ts, server/drivers/agents-thread-post-tool.ts, server/drivers/agents-thread-title-tool.ts, server/thread-notes.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.threads

import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.uuid.Uuid

internal object BotThreadTools {
    fun isWrite(name: String): Boolean =
        name in setOf("open_thread", "post_to_thread", "rename_thread", "thread_notes_update")

    fun build(threads: BotThreads, botId: Uuid, sourceId: Uuid, memoryEnabled: Boolean): List<Tool> =
        buildList {
            add(tool("list_threads", "List your own conversations, newest first. Pass page (starting at 1) for older results.",
                mapOf("page" to "integer"), emptyList()) {
                threads.list(botId, sourceId, (it["page"] as? JsonPrimitive)?.intOrNull ?: 1)
            })
            add(tool("open_thread", "Open a separate conversation on yourself when the person asks. Give it a short title and an optional opening message written by you. This does not start a turn.",
                strings("title", "message"), listOf("title")) {
                val id = threads.openFromTool(botId, sourceId, it.required("title"), it.text("message"))
                "Opened conversation $id."
            })
            add(tool("post_to_thread", "Leave one message in another open conversation of yours, using an id from list_threads. The message is from you and starts no turn. Reuse delivery_id when retrying the same delivery.",
                strings("thread_id", "message", "delivery_id"), listOf("thread_id", "message")) {
                threads.post(botId, sourceId, Uuid.parse(it.required("thread_id")), it.required("message"), it.text("delivery_id"))
                "Message recorded in the destination conversation."
            })
            add(tool("rename_thread", "Rename one of your own open conversations with a single short line. Omit thread_id for this conversation. Rename a title chosen by the person only when asked.",
                strings("title", "thread_id"), listOf("title")) {
                val target = it.text("thread_id")?.let(Uuid::parse) ?: sourceId
                threads.rename(botId, sourceId, target, it.required("title"))
                "Renamed conversation $target."
            })
            if (memoryEnabled) {
                add(tool("thread_notes_update", "Save a fact only for the current conversation. Use action append with text, or forget with old_text to remove matching lines. Use memory_update for facts that apply to all conversations.",
                    strings("action", "text", "old_text"), listOf("action")) {
                    threads.updateNotes(botId, sourceId, it.required("action"), it.text("text"), it.text("old_text"))
                })
            }
        }

    private fun strings(vararg fields: String) = fields.associateWith { "string" }

    private fun tool(
        name: String,
        description: String,
        fields: Map<String, String>,
        required: List<String>,
        execute: suspend (JsonObject) -> String,
    ) = Tool(
        name = name,
        description = description,
        parameters = {
            InputSchema.Obj(buildJsonObject {
                fields.forEach { (field, type) ->
                    put(field, buildJsonObject { put("type", type) })
                }
            }, required = required)
        },
        execute = { args ->
            val result = try {
                execute(args.jsonObject)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                "Conversation operation failed: ${e.message}"
            } catch (e: IllegalStateException) {
                "Conversation operation failed: ${e.message}"
            } catch (_: java.io.IOException) {
                "Could not save the conversation change."
            }
            listOf(UIMessagePart.Text(result))
        },
    )

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.required(key: String): String =
        requireNotNull(text(key)?.takeIf(String::isNotBlank)) { "$key is required." }
}
