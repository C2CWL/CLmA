package com.clma.ai.core

import com.clma.ai.provider.Model
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A tool the model may call. Only [name], [description] and [parameters] describe it to the model; the lambdas run locally. */
@Serializable
data class Tool(
    val name: String,
    val description: String,
    val parameters: () -> InputSchema? = { null },
    val systemPrompt: (model: Model, messages: List<UIMessage>) -> String = { _, _ -> "" },
    val needsApproval: (JsonElement) -> Boolean = { false },
    /**
     * Optional progress text while [execute] is still running. Shown in the UI only: it is not tool output,
     * is never sent to the model and does not complete the call. Null means there is no live snapshot.
     */
    val progress: (suspend () -> String?)? = null,
    val execute: suspend (JsonElement) -> List<UIMessagePart>,
)

/** JSON schema of a tool's input. */
@Serializable
sealed class InputSchema {
    @Serializable
    @SerialName("object")
    data class Obj(
        val properties: JsonObject,
        val required: List<String>? = null,
        // Responses may otherwise promote optional fields to required during strict normalization.
        @kotlinx.serialization.Transient val preserveOptionalFields: Boolean = false,
    ) : InputSchema()
}
