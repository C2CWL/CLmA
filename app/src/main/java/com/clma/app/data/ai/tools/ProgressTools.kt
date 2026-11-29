package com.clma.app.data.ai.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart

/**
 * Builds `update_progress` and `handoff_conversation`.
 *
 * The progress card is the model's own notes for this conversation: full overwrite, never
 * appended, and not evidence — tool results and live state win. Handoff starts a new
 * conversation of the same assistant from the text the model writes here; the stored card
 * is not copied across.
 */
fun buildProgressTools(
    onUpdateProgress: suspend (String, String, String, String, String) -> String,
    onHandoff: suspend (String?, String) -> String,
): List<Tool> = listOf(
    Tool(
        name = "update_progress",
        description = """
            Overwrite this conversation's short progress card. Call it when the goal changes,
            a step finishes, or you get stuck — not on every turn. The whole card is replaced;
            do not append. The five fields together must stay under ${ConversationProgress.MAX_CHARS} characters.

            The card is your own notes, not evidence. Tool results and the current conversation
            win when they disagree. Leave a field empty when there is nothing to say.
        """.trimIndent(),
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    put("goal", progressField("What the user is trying to get done."))
                    put("done", progressField("What is already finished."))
                    put("in_progress", progressField("What is underway right now."))
                    put("next", progressField("The next concrete step."))
                    put("facts", progressField("Ids, paths and decisions later turns still need."))
                },
                required = emptyList(),
            )
        },
        execute = {
            val obj = it.jsonObject
            listOf(
                UIMessagePart.Text(
                    onUpdateProgress(
                        obj.progressField("goal"),
                        obj.progressField("done"),
                        obj.progressField("in_progress"),
                        obj.progressField("next"),
                        obj.progressField("facts"),
                    )
                )
            )
        },
    ),
    Tool(
        name = "handoff_conversation",
        description = """
            Start a new conversation of this same assistant. Use it when the user asks to
            continue in a new chat, or when this conversation is too long to keep compressing.

            Write the handoff yourself in `body`. That text becomes the new conversation's
            first message and is the only context it starts from: the progress card is not
            copied, and this conversation is left untouched. Include the goal, what is done,
            what is in progress, the next step, and the facts the next chat cannot recover
            (ids, paths, decisions). Do not paste raw history. Stay under ${HandoffLimits.MAX_BODY_CHARS} characters.
        """.trimIndent(),
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    put("title", buildJsonObject {
                        put("type", "string")
                        put(
                            "description",
                            "Optional short title for the new conversation, at most " +
                                "${HandoffLimits.MAX_TITLE_CHARS} characters. The first line of body is used when omitted.",
                        )
                    })
                    put("body", buildJsonObject {
                        put("type", "string")
                        put(
                            "description",
                            "Handoff text for the new conversation. At most " +
                                "${HandoffLimits.MAX_BODY_CHARS} characters.",
                        )
                    })
                },
                required = listOf("body"),
            )
        },
        execute = {
            val obj = it.jsonObject
            val title = obj["title"]?.jsonPrimitive?.contentOrNull
            val body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
            listOf(UIMessagePart.Text(onHandoff(title, body)))
        },
    ),
)

private fun progressField(description: String) = buildJsonObject {
    put("type", "string")
    put("description", description)
}

private fun JsonObject.progressField(name: String): String =
    this[name]?.jsonPrimitive?.contentOrNull.orEmpty()

internal fun progressResultJson(ok: Boolean, chars: Int, note: String): String =
    Json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("ok", ok)
            put("chars", chars)
            if (note.isNotEmpty()) put("note", note)
        },
    )

internal fun handoffResultJson(ok: Boolean, conversationId: String, note: String): String =
    Json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("ok", ok)
            if (conversationId.isNotEmpty()) put("conversationId", conversationId)
            if (note.isNotEmpty()) put("note", note)
        },
    )
