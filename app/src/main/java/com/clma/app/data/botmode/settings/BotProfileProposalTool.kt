// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/profile-requests.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.settings

import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

internal object BotProfileProposalTool {
    const val NAME = "propose_profile_change"

    fun create(store: BotProfileStore, botId: String, eligible: () -> Boolean) = Tool(
        name = NAME,
        description = "Propose changes to your own Bot description or role instructions for the owner to review. " +
            "Provide full replacement text for each changed field. The proposal has no effect until approved in Bot info.",
        parameters = {
            InputSchema.Obj(buildJsonObject {
                put("reason", textField(500))
                put("description", textField(BOT_DESCRIPTION_MAX_LENGTH))
                put("soul", textField(BOT_SOUL_MAX_LENGTH))
            }, required = listOf("reason"))
        },
        execute = { raw ->
            val result = try {
                require(eligible()) { "The Bot is unavailable." }
                val args = raw as? JsonObject ?: throw IllegalArgumentException("Expected an object.")
                fun read(key: String): String? = args[key]?.let {
                    require(it is JsonPrimitive && it.isString) { "Expected text for ${key}." }
                    it.content
                }
                val reason = requireNotNull(read("reason"))
                val id = store.propose(botId, read("soul"), read("description"), reason)
                buildJsonObject { put("proposal_id", id) }
            } catch (e: IllegalArgumentException) {
                buildJsonObject { put("error", e.message.orEmpty()) }
            } catch (_: IOException) {
                buildJsonObject { put("error", "Could not save the proposal.") }
            }
            listOf(UIMessagePart.Text(result.toString()))
        },
    )

    private fun textField(max: Int) = buildJsonObject {
        put("type", "string")
        put("maxLength", max)
    }
}
