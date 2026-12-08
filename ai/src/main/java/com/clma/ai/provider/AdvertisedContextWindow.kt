package com.clma.ai.provider

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Known positive context windows; output-only limits and malformed fields are not windows. */
fun JsonObject.advertisedContextWindow(vararg fields: String): Int? =
    fields.firstNotNullOfOrNull { field ->
        (this[field] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
    }

internal fun JsonObject.compatibleAdvertisedContextWindow(): Int? =
    advertisedContextWindow("context_length", "context_window", "contextLength", "contextWindow")

/** Refresh exact IDs without overwriting their manual values, overrides or custom fields. */
fun List<Model>.withRefreshedContextWindows(discovered: List<Model>): List<Model> {
    val windowsById = discovered.groupBy { it.modelId }.mapValues { (_, rows) ->
        rows.mapNotNull { it.advertisedContextLength?.takeIf { value -> value > 0 } }
            .distinct().singleOrNull()
    }
    return map { model ->
        val window = windowsById[model.modelId]
        if (model.providerOverwrite == null && window != null && window != model.advertisedContextLength) {
            model.copy(advertisedContextLength = window)
        } else model
    }
}

/** Value applicable to the route; a per-model override may point to a different service. */
fun Model.reportedContextLength(): Int? =
    advertisedContextLength?.takeIf { it > 0 && providerOverwrite == null }
