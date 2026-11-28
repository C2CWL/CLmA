// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/host/person-waits.ts, server/host/wait-words.ts, server/routes/waits.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.inbox

import android.content.Context
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.model.Conversation
import com.clma.app.service.BotFollowUpWorker
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.uuid.Uuid

internal const val BOT_FOLLOW_UP_TOOL = "bot_follow_up"

internal fun botFollowUpTool(context: Context, conversation: () -> Conversation) = Tool(
    name = BOT_FOLLOW_UP_TOOL,
    description = "Record one outstanding reply in this conversation and schedule a local reminder. " +
        "Use only when requested by the user. A new chat reply settles a wait for the user. " +
        "A new follow-up replaces the existing one for this conversation.",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("person", buildJsonObject {
                    put("type", "string")
                    put("description", "Who owes the reply")
                    put("maxLength", 80)
                })
                put("subject", buildJsonObject {
                    put("type", "string")
                    put("description", "What you are waiting for")
                    put("maxLength", 240)
                })
                put("wait_for_user", buildJsonObject { put("type", "boolean") })
                put("remind_in_minutes", buildJsonObject {
                    put("type", "integer")
                    put("minimum", 1)
                    put("maximum", 43200)
                })
            },
            required = listOf("person", "subject", "wait_for_user", "remind_in_minutes"),
        )
    },
    needsApproval = { true },
    execute = { raw ->
        val result = try {
            val args = raw as? JsonObject ?: error("Expected an object.")
            val person = (args["person"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
            val subject = (args["subject"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
            val minutes = (args["remind_in_minutes"] as? JsonPrimitive)?.intOrNull
            val user = (args["wait_for_user"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
            require(person.length in 1..80 && subject.length in 1..240) { "Provide a person and a short subject." }
            require(minutes != null && minutes in 1..43200 && user != null) {
                "Provide a reminder in 1–43200 minutes and specify whether you are waiting for the user."
            }
            val thread = conversation()
            val followUp = PersonFollowUp(
                id = Uuid.random().toString(),
                assistantId = thread.assistantId.toString(),
                person = person,
                subject = subject,
                dueAt = System.currentTimeMillis() + minutes * 60_000L,
                lastUserMessage = thread.inboxLastUserMessage().takeIf { user },
            )
            BotFollowUpWorker.schedule(context, thread.id, followUp)
            "Follow-up recorded. A local check is scheduled."
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            e.message.orEmpty()
        } catch (_: Exception) {
            "Could not schedule a local follow-up."
        }
        listOf(UIMessagePart.Text(result))
    },
)
