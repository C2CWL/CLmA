// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/skill-burger/RunBurger.tsx, server/saved-steps/replay.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.actions

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.service.ChatService
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlin.uuid.Uuid

internal object BotSkillRuns {
    const val TOOL = "report_bot_skill_step"
    private const val KEY = "bot_skill_run"
    private const val RECORDED = "Step status recorded."

    enum class Status { PENDING, RUNNING, DONE, FAILED }

    @Serializable
    data class Run(val name: String, val steps: List<String>)

    data class Progress(val run: Run, val statuses: List<Status>)

    fun request(prefix: String, skill: BotSkill, values: Map<String, String>): UIMessagePart.Text =
        UIMessagePart.Text(
            prefix + "\n\n" + skill.runInstructions(values),
            metadata = buildJsonObject {
                put(KEY, Json.encodeToJsonElement(Run.serializer(), Run(skill.name, skill.steps)))
            },
        )

    private fun UIMessage.run(): Run? {
        if (role != MessageRole.USER) return null
        val metadata = parts.singleOrNull()?.metadata?.get(KEY) ?: return null
        return runCatching { Json.decodeFromJsonElement(Run.serializer(), metadata) }.getOrNull()
            ?.takeIf { it.steps.size in 1..20 }
    }

    fun isRunRequest(message: UIMessage?) = message?.run() != null

    fun tool(bot: Uuid, chat: Uuid, service: ChatService) = botActionTool(
        TOOL,
        "Report progress for a saved skill launched by the user in this turn. " +
            "Call separately before starting each step and again after observing its outcome.",
        mapOf("step" to "One-based step number", "status" to "running, done, or failed"),
        listOf("step", "status"),
    ) { args ->
        check(service.hasBotActionConversation(bot, chat)) { "Bot conversation unavailable." }
        val request = service.getConversationFlow(chat).value.currentMessages.lastOrNull { it.role == MessageRole.USER }
        val run = request?.run() ?: error("No saved skill run in this turn.")
        val step = args.actionText("step", 2).toIntOrNull()
        require(step != null && step in 1..run.steps.size) { "Invalid step." }
        require(status(args.actionText("status", 7)) != null) { "Invalid step status." }
        RECORDED
    }

    fun progress(messages: List<UIMessage>, loading: Boolean): Map<Uuid, Progress> = buildMap {
        var start = messages.indexOfFirst { it.role == MessageRole.USER }
        while (start >= 0 && start < messages.size) {
            var end = start + 1
            while (end < messages.size && messages[end].role != MessageRole.USER) end++
            val request = messages[start]
            request.run()?.let { run ->
                val turn = messages.subList(start + 1, end)
                val statuses = states(run, turn)
                val awaitingApproval = turn.lastOrNull()?.getTools()?.any { it.isPending } == true
                val active = end == messages.size && (loading || awaitingApproval)
                if (!active) {
                    val running = statuses.indexOf(Status.RUNNING)
                    if (running >= 0) statuses[running] = Status.FAILED
                }
                put(request.id, Progress(run, statuses))
            }
            start = end
        }
    }

    private fun states(run: Run, messages: List<UIMessage>): MutableList<Status> {
        val states = MutableList(run.steps.size) { Status.PENDING }
        messages.filter { it.role == MessageRole.ASSISTANT }.forEach { message ->
            message.getTools().forEach toolLoop@{ tool ->
                if (tool.toolName != TOOL || tool.approvalState is ToolApprovalState.Denied ||
                    (tool.output.singleOrNull() as? UIMessagePart.Text)?.text != RECORDED
                ) return@toolLoop
                val args = tool.inputAsJsonObject()
                val step = (args["step"] as? JsonPrimitive)?.contentOrNull?.trim()
                    ?.toIntOrNull()?.minus(1) ?: return@toolLoop
                val status = status((args["status"] as? JsonPrimitive)?.contentOrNull?.trim())
                    ?: return@toolLoop
                apply(states, step, status)
            }
        }
        return states
    }

    private fun status(value: String?): Status? = when (value) {
        "running" -> Status.RUNNING
        "done" -> Status.DONE
        "failed" -> Status.FAILED
        else -> null
    }

    private fun apply(states: MutableList<Status>, step: Int, status: Status) {
        if (step < 0 || step != states.indexOfFirst { it != Status.DONE }) return
        val allowed = when (states[step]) {
            Status.PENDING -> status == Status.RUNNING
            Status.RUNNING -> status == Status.DONE || status == Status.FAILED
            Status.DONE, Status.FAILED -> false
        }
        if (allowed) states[step] = status
    }
}
