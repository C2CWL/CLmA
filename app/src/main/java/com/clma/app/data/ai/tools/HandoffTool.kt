package com.clma.app.data.ai.tools

import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.ConversationHandoff
import com.clma.app.data.ai.HandoffDraft
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The model can offer text for review, never create a conversation or send a message. */
internal fun buildHandoffTool(onDraft: (HandoffDraft) -> Unit): Tool = Tool(
    name = "handoff_conversation",
    description = """
        Prepare an editable draft for continuing in a normal new chat with the same assistant.
        Use only at the user's request (e.g. 换个新对话继续 / 交接到新对话 / 写交接稿 / continue in a new chat).
        Do NOT use handoff to work around a full context window or a context-budget reminder when
        the task can continue in this chat; use compact_context for in-place compression instead.
        A follow-up like "你可以交接，有工具" refers to new-chat handoff when that is what you just discussed.
        This is NOT delegation, background execution, memory, or in-place compaction. Never substitute
        subagent_dispatch or mission_dispatch, even if this tool is unavailable. Do not run the next task.
        Write a fresh, concise note in the user's language. Lead with unfinished work, the next concrete
        step, how to verify it, and blockers. Carry only relevant decisions, verified results, and exact
        paths/IDs. Separate recommendations from decisions and plans from verified results. Omit old
        detours, raw logs, secrets and approvals. The user reviews the text; only they can create and open
        the new chat. A successful tool result means a draft was offered, not that a chat was created.
    """.trimIndent(),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("title", buildJsonObject {
                    put("type", "string")
                    put("description", "Optional short task title (up to ${ConversationHandoff.MAX_TITLE_CHARS} characters).")
                })
                put("body", buildJsonObject {
                    put("type", "string")
                    put("description", "Self-contained handoff draft, up to ${ConversationHandoff.MAX_BODY_CHARS} characters.")
                })
            },
            required = listOf("body"),
        )
    },
    execute = { input ->
        val obj = input as? JsonObject
        fun field(name: String): String? = (obj?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content
        val draft = ConversationHandoff.generatedDraft(field("title"), field("body").orEmpty())
        val result = if (draft == null) {
            """{"ok":false,"note":"Supply a nonempty body within ${ConversationHandoff.MAX_BODY_CHARS} characters."}"""
        } else {
            onDraft(draft)
            """{"ok":true,"status":"draft_ready","note":"A draft was offered to the chat UI. No new chat was created or run."}"""
        }
        listOf(UIMessagePart.Text(result))
    },
)
