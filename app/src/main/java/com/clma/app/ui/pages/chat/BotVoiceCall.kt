// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), docs/voice-mode.md, src/components/CallView.tsx, src/components/GroupCallView.tsx, server/host/live-approval.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.chat

import android.content.Context
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.ai.tools.ToolApprovalPolicy
import com.clma.app.data.ai.tools.ToolDisplayNames
import com.clma.app.service.ChatService
import com.clma.app.ui.components.message.AskUserQuestion
import com.clma.app.ui.components.message.parseAskUserQuestions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.uuid.Uuid

internal class BotVoiceCall(
    private val context: Context,
    private val chatService: ChatService,
    private val targets: suspend (String) -> List<Target>,
    private val isAvailable: (Target) -> Boolean,
) {
    internal data class Target(val botId: Uuid, val name: String, val conversationId: Uuid, val message: String)

    private data class Prompt(
        val target: Target,
        val tool: UIMessagePart.Tool,
        val questions: List<AskUserQuestion>,
        val answers: MutableMap<String, String> = linkedMapOf(),
    )

    private var prompt: Prompt? = null
    private val remaining = ArrayDeque<Target>()

    suspend fun turn(text: String, speak: suspend (String) -> Unit, announceProgress: () -> Boolean) {
        val waiting = prompt
        if (waiting == null) {
            remaining.addAll(targets(text))
            if (remaining.isEmpty()) speak(context.getString(R.string.bot_voice_member_unavailable))
        } else {
            resume(waiting, text, speak, announceProgress)
        }

        while (prompt == null && remaining.isNotEmpty()) {
            val target = remaining.removeFirst()
            if (!isAvailable(target)) {
                speak(context.getString(R.string.bot_voice_member_unavailable))
                continue
            }
            val id = target.conversationId
            chatService.addConversationReference(id)
            try {
                val reply = try {
                    chatService.enqueueVoiceMessage(id, target.message, expectedBotId = target.botId)
                } catch (failure: IllegalStateException) {
                    if (chatService.getGenerationJobStateFlow(id).first() == null && presentPending(target, speak)) {
                        continue
                    }
                    speak(context.getString(R.string.bot_voice_reply, target.name, failure.message.orEmpty()))
                    continue
                }
                announceWork(target, reply, speak, announceProgress)
                val words = try {
                    reply.await()
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    null
                }
                // Reply waiters can complete just before the generation job releases the slot.
                chatService.getGenerationJobStateFlow(id).first()?.join()
                if (!presentPending(target, speak)) {
                    sayReply(target, words, speak)
                }
            } finally {
                chatService.removeConversationReference(id)
            }
        }
    }

    private suspend fun announceWork(
        target: Target,
        work: kotlinx.coroutines.Job,
        speak: suspend (String) -> Unit,
        announceProgress: () -> Boolean,
    ) {
        if (work.isCompleted || !announceProgress()) return
        speak(context.getString(R.string.bot_voice_working, target.name))
        withTimeoutOrNull(12_000) { work.join() }
        if (!work.isCompleted && announceProgress()) {
            speak(context.getString(R.string.bot_voice_still_working, target.name))
        }
    }

    private fun pendingTools(target: Target): List<UIMessagePart.Tool> =
        chatService.getConversationFlow(target.conversationId).value
            .takeIf { isAvailable(target) && it.assistantId == target.botId }
            ?.currentMessages.orEmpty().flatMap { it.getTools() }.filter { it.isPending }

    private suspend fun presentPending(target: Target, speak: suspend (String) -> Unit): Boolean {
        val tool = pendingTools(target).firstOrNull() ?: return false
        val questions = if (tool.toolName == ToolApprovalPolicy.ASK_USER_TOOL_NAME) {
            parseAskUserQuestions(tool.inputAsJson())
        } else {
            emptyList()
        }
        if (tool.toolName == ToolApprovalPolicy.REQUEST_SECRET_TOOL_NAME ||
            (tool.toolName == ToolApprovalPolicy.ASK_USER_TOOL_NAME &&
                (questions.isEmpty() || questions.any { it.id.isBlank() || it.question.isBlank() } ||
                    questions.distinctBy { it.id }.size != questions.size))
        ) {
            speak(context.getString(R.string.bot_voice_check_chat, target.name))
            return true
        }
        val waiting = Prompt(target, tool, questions)
        prompt = waiting
        sayPrompt(waiting, speak)
        return true
    }

    private suspend fun sayPrompt(waiting: Prompt, speak: suspend (String) -> Unit) {
        val question = waiting.questions.getOrNull(waiting.answers.size)
        if (question != null) {
            val words = listOf(question.question, question.options.joinToString("、")).filter { it.isNotBlank() }
            speak(context.getString(R.string.bot_voice_reply, waiting.target.name, words.joinToString(". ")))
        } else {
            val name = ToolDisplayNames.resFor(waiting.tool.toolName)?.let { context.getString(it.name) }
                ?: waiting.tool.toolName
            speak(context.getString(
                R.string.bot_voice_approval, waiting.target.name, name,
                context.getString(R.string.bot_voice_approve), context.getString(R.string.bot_voice_deny),
            ))
        }
    }

    private suspend fun resume(
        waiting: Prompt,
        text: String,
        speak: suspend (String) -> Unit,
        announceProgress: () -> Boolean,
    ) {
        val target = waiting.target
        val id = target.conversationId
        chatService.addConversationReference(id)
        try {
            // A channel topic can be evicted while we wait for a spoken answer.
            chatService.initializeConversation(id, selectAssistant = false)
            val tool = pendingTools(target).firstOrNull { it.toolCallId == waiting.tool.toolCallId }
            if (tool != waiting.tool) {
                prompt = null
                speak(context.getString(R.string.bot_voice_request_changed))
                presentPending(target, speak)
                return
            }

            val answer: String?
            val approved: Boolean
            if (waiting.questions.isNotEmpty()) {
                val question = waiting.questions[waiting.answers.size]
                waiting.answers[question.id] = text
                if (waiting.answers.size < waiting.questions.size) {
                    sayPrompt(waiting, speak)
                    return
                }
                answer = buildJsonObject {
                    put("answers", buildJsonObject {
                        waiting.answers.forEach { (key, value) -> put(key, value) }
                    })
                }.toString()
                approved = true
            } else {
                answer = null
                approved = when (parseVoiceApproval(
                    text, context.getString(R.string.bot_voice_approve), context.getString(R.string.bot_voice_deny),
                )) {
                    VoiceApproval.Approve -> true
                    VoiceApproval.Deny -> false
                    null -> {
                        sayPrompt(waiting, speak)
                        return
                    }
                }
            }

            prompt = null
            val before = chatService.getConversationFlow(id).value.currentMessages.associateBy { it.id }
            val work = chatService.handleToolApproval(
                id, waiting.tool.toolCallId, approved, answer = answer,
                expectedVoiceBotId = target.botId, expectedVoiceTool = waiting.tool,
            )
            if (work != null) {
                announceWork(target, work, speak, announceProgress)
                work.join()
            }
            if (!presentPending(target, speak)) {
                val words = chatService.getConversationFlow(id).value.currentMessages
                    .filter { it.role == MessageRole.ASSISTANT && it.toText().trim() != before[it.id]?.toText()?.trim() }
                    .joinToString("\n") { it.toText() }
                if (words.isNotBlank()) sayReply(target, words, speak)
            }
        } finally {
            chatService.removeConversationReference(id)
        }
    }

    private suspend fun sayReply(target: Target, text: String?, speak: suspend (String) -> Unit) {
        if (!isAvailable(target)) return
        speak(if (!text.isNullOrBlank()) {
            context.getString(R.string.bot_voice_reply, target.name, text)
        } else {
            context.getString(R.string.bot_voice_check_chat, target.name)
        })
    }
}
