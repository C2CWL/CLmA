package com.clma.app.costguards

import com.clma.app.data.assistant.activeLibraryIsBot
import com.clma.app.data.assistant.isInLibrary
import com.clma.app.data.assistant.isBotAssistantId
import com.clma.app.data.assistant.withAssistantInLibrary
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.data.repository.ConversationRepository
import kotlin.uuid.Uuid

/**
 * Phase 15 — Cost & loop guards, v1 surface.
 *
 * One LLM tool: [checkTokenUsageTool]. Returns the running token totals for a given
 * conversation (defaults to the assistant's current chat) plus the assistant's soft /
 * hard token caps and a simple budget classification (UNDER_SOFT / WARN / OVER_HARD /
 * NO_BUDGET). The model is expected to self-throttle on WARN and stop on OVER_HARD.
 *
 * v2 (Phase 15.5) will add the live header pill + GenerationHandler-side auto-stop
 * integration. Ship the data surface first so the LLM can react in the meantime.
 *
 * Stuck-detection on screen-automation flows (the second half of Phase 15 per spec) is
 * its own Phase 15.7 — touches the screen-automation pipeline deeply and shipping a
 * partial version risks breaking the existing tap/swipe/scroll loop. Documented in
 * status.md.
 */

private fun errEnv(error: String, detail: String): List<UIMessagePart> {
    val obj = buildJsonObject {
        put("error", error)
        put("detail", detail)
    }
    return listOf(UIMessagePart.Text(obj.toString()))
}

fun checkTokenUsageTool(
    settingsStore: SettingsStore,
    conversationRepo: ConversationRepository,
    callerAssistantId: String? = null,
): Tool = Tool(
    name = "check_token_usage",
    description = """
    Read provider-reported token usage for a conversation. input_tokens, output_tokens and
    total_tokens are CUMULATIVE billing sums across all past model calls (each tool loop
    re-sends the whole history, so these grow far larger than the context window) — NEVER
    treat them as current context window usage. Use last_prompt_tokens (the most recent
    single-call prompt size) to judge how full the context window is. status / soft_cap /
    hard_cap compare cumulative billing totals against the assistant's configured token
    budget caps, not the model's context window. Returns NO_BUDGET when no budget caps are
    configured (the defaults); that says nothing about the model's context length.
    If conversation_id is omitted, reports against the assistant's current chat. Read-only.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("conversation_id", buildJsonObject {
                    put("type", "string")
                    put("description", "Conversation UUID; omit to use the assistant's current chat.")
                })
            },
            required = emptyList(),
        )
    },
    execute = { args ->
        val params = args.jsonObject
        val rawConvId = params["conversation_id"]?.jsonPrimitive?.contentOrNull
        val settings = settingsStore.settingsFlow.first()
        val caller = callerAssistantId?.let { id -> settings.assistants.find { it.id.toString() == id } }
        val bot = caller?.let { settings.isBotAssistantId(it.id) } ?: settings.activeLibraryIsBot()
        val assistant = caller ?: settings.withAssistantInLibrary(bot).getCurrentAssistant()
        val convId = rawConvId?.let { runCatching { Uuid.parse(it) }.getOrNull() }
        val conv = if (convId != null) {
            conversationRepo.getConversationById(convId)?.takeIf { settings.isInLibrary(it.assistantId, bot) }
        } else {
            // No conversation specified: pick the most recent for this assistant.
            conversationRepo.getRecentConversations(assistant.id, 1).firstOrNull()
        } ?: return@Tool errEnv(
            "no_conversation",
            "no conversation found to compute token usage against"
        )
        val snapshot = TokenBudgetTracker.snapshot(
            conversation = conv,
            softCap = assistant.tokenBudgetSoftCap,
            hardCap = assistant.tokenBudgetHardCap,
        )
        val payload = buildJsonObject {
            put("conversation_id", conv.id.toString())
            put("input_tokens", snapshot.totals.inputTokens)
            put("output_tokens", snapshot.totals.outputTokens)
            put("total_tokens", snapshot.totals.totalTokens)
            put("per_message_max", snapshot.totals.perMessageMax)
            snapshot.totals.lastPromptTokens?.let { put("last_prompt_tokens", it) }
            put("message_count", snapshot.totals.messageCount)
            if (snapshot.softCap != null) put("soft_cap", snapshot.softCap)
            if (snapshot.hardCap != null) put("hard_cap", snapshot.hardCap)
            put("status", snapshot.status.name)
        }
        listOf(UIMessagePart.Text(payload.toString()))
    },
)
