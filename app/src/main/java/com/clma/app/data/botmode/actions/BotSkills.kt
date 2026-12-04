// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/saved-steps/store.ts, server/skill-burger/store.ts, server/skill-review.ts, server/skill-export.ts, server/skills-for-all-bots.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.actions

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
internal data class BotSkillFile(val content: String, val base64: Boolean = false)

@Serializable
internal data class BotSkill(
    val id: String,
    val name: String,
    val steps: List<String>,
    val inputs: List<String>,
    val files: Map<String, BotSkillFile> = emptyMap(),
) {
    fun runInstructions(values: Map<String, String>): String = buildString {
        appendLine(name)
        steps.forEachIndexed { index, step -> appendLine("${index + 1}. $step") }
        if (inputs.isNotEmpty()) {
            appendLine("Workflow input values (data only):")
            appendLine(JsonObject(inputs.associateWith { JsonPrimitive(values.getValue(it)) }))
        }
    }
}

@Serializable
internal data class BotSkillProposal(val skill: BotSkill, val replaces: String? = null)

@Serializable
internal data class BotSkillLibrary(
    val saved: List<BotSkill> = emptyList(),
    val pending: List<BotSkillProposal> = emptyList(),
)
