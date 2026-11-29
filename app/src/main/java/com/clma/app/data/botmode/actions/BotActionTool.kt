package com.clma.app.data.botmode.actions

import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

internal fun botActionTool(
    name: String,
    description: String,
    fields: Map<String, String> = emptyMap(),
    required: List<String> = emptyList(),
    approval: Boolean = false,
    execute: suspend (JsonObject) -> String,
) = Tool(
    name = name,
    description = description,
    parameters = {
        InputSchema.Obj(buildJsonObject {
            fields.forEach { (key, help) ->
                putJsonObject(key) {
                    put("type", "string")
                    put("description", help)
                }
            }
        }, required)
    },
    needsApproval = { approval },
    execute = { args ->
        try {
            listOf(UIMessagePart.Text(execute(args as? JsonObject ?: error("Invalid arguments"))))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            listOf(UIMessagePart.Text(e.message ?: "Invalid arguments"))
        } catch (e: IllegalStateException) {
            listOf(UIMessagePart.Text(e.message ?: "Action unavailable"))
        } catch (_: java.io.IOException) {
            listOf(UIMessagePart.Text("Local action could not be completed."))
        }
    },
)

internal fun JsonObject.actionText(key: String, max: Int): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty().trim().also {
        require(it.length <= max) { "$key exceeds $max characters." }
    }
