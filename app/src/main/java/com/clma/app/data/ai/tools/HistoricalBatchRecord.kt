// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/burst/manager.ts, server/routes/burst.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.ai.tools

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement

/** Decode archived batch plans and outcomes without registering a tool or running a model. */
internal object HistoricalBatchRecord {
    const val NAME = RetiredChatToolIds.BATCH
    private const val MAX_ITEMS = 8
    private const val MAX_ITEM_LENGTH = 2_000
    private const val MAX_INSTRUCTIONS_LENGTH = 2_000
    private const val MAX_TITLE_LENGTH = 120
    @Serializable
    data class Plan(val task: String, val instructions: String, val items: List<String>)

    @Serializable
    enum class Failure { TIMEOUT, EMPTY, MODEL_ERROR }

    @Serializable
    data class Outcome(val text: String = "", val failure: Failure? = null)

    @Serializable
    data class Result(val items: List<Outcome>, val summary: String = "")

    fun parse(input: JsonElement): Plan? =
        runCatching { Json.decodeFromJsonElement<Plan>(input) }.getOrNull()?.takeIf { plan ->
            plan.task.isNotBlank() && plan.task.length <= MAX_TITLE_LENGTH &&
                plan.instructions.isNotBlank() && plan.instructions.length <= MAX_INSTRUCTIONS_LENGTH &&
                plan.items.size in 1..MAX_ITEMS &&
                plan.items.all { it.isNotBlank() && it.length <= MAX_ITEM_LENGTH }
        }
}
