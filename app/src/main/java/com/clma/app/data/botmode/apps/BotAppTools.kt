// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/chat-apps.ts, server/local-apps/service.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.apps

import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import kotlin.uuid.Uuid

internal const val SAVE_BOT_APP = "bot_app_save"
internal const val READ_BOT_APP = "bot_app_read"
internal const val MOUNT_CHAT_MCP = "mcp_mount_conversation"
internal const val LOCAL_APP_CARD = "clma.bot.app"
internal const val MCP_APP_CARD = "clma.bot.mcp_app"

internal fun JsonObject.string(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun appTool(
    name: String,
    description: String,
    fields: Map<String, Pair<String, String>>,
    required: List<String>,
    needsApproval: Boolean,
    execute: suspend (JsonObject) -> List<UIMessagePart>,
) = Tool(
    name = name,
    description = description,
    parameters = {
        InputSchema.Obj(buildJsonObject {
            fields.forEach { (name, field) ->
                put(name, buildJsonObject {
                    put("type", field.first)
                    put("description", field.second)
                })
            }
        }, required = required)
    },
    needsApproval = { needsApproval },
    execute = { args ->
        try {
            execute(args.jsonObject)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (invalid: IllegalArgumentException) {
            listOf(UIMessagePart.Text(invalid.message ?: "Invalid arguments"))
        } catch (_: Exception) {
            listOf(UIMessagePart.Text("The app operation could not be completed."))
        }
    },
)

internal fun localAppTools(
    store: BotAppStore,
    bot: Uuid,
    conversation: Uuid,
    eligible: () -> Boolean,
): List<Tool> = listOf(
    appTool(
        SAVE_BOT_APP,
        "Create an interactive mini app in chat, or replace its HTML in a new saved revision. " +
            "Use self-contained HTML, CSS and JavaScript. Inline assets or use data URLs. " +
            "The page runs offline without network, files or native APIs. To revise, read the app " +
            "first and supply its app_id and revision. A successful save automatically shows an app card.",
        mapOf(
            "title" to ("string" to "App title"),
            "html" to ("string" to "Complete self-contained HTML document"),
            "app_id" to ("string" to "Omit to create. Use the existing ID to revise."),
            "revision" to ("integer" to "Current revision when replacing an existing app"),
        ),
        listOf("title", "html"),
        needsApproval = true,
    ) { args ->
        val app = store.save(
            bot, conversation, args.string("app_id")?.let(Uuid::parse),
            (args["revision"] as? JsonPrimitive)?.intOrNull,
            args.string("title").orEmpty(), args.string("html").orEmpty(), eligible,
        )
        listOf(UIMessagePart.Text(
            "Saved app_id=${app.id}, revision=${app.revision}.",
            buildJsonObject {
                put(LOCAL_APP_CARD, app.id)
                put("bot", bot.toString())
                put("conversation", conversation.toString())
            },
        ))
    },
    appTool(
        READ_BOT_APP,
        "Read the source and revision of an app in this conversation before revising it. " +
            "Omit app_id to list the apps in this conversation.",
        mapOf("app_id" to ("string" to "App ID")),
        emptyList(),
        needsApproval = false,
    ) { args ->
        check(eligible())
        val id = args.string("app_id")?.let(Uuid::parse)
        val result = if (id == null) {
            buildJsonArray {
                store.list(bot).filter { it.conversation == conversation.toString() }.forEach { app ->
                    add(buildJsonObject {
                        put("app_id", app.id)
                        put("revision", app.revision)
                        put("title", app.title)
                    })
                }
            }
        } else {
            val app = requireNotNull(store.get(bot, id)?.takeIf { it.conversation == conversation.toString() }) {
                "App not found in this conversation"
            }
            buildJsonObject {
                put("app_id", app.id)
                put("revision", app.revision)
                put("title", app.title)
                put("html", app.pages.last())
            }
        }
        check(eligible())
        listOf(UIMessagePart.Text(result.toString()))
    },
)
