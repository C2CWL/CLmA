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

/** The progress card is the model's overwrite-only scratch note, not evidence. */
fun buildProgressTool(
    onUpdateProgress: suspend (String, String, String, String, String) -> String,
): Tool = Tool(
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
