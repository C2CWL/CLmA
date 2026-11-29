// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), docs/mcp-server.md, server/mcp-server-app.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.local

import android.os.SystemClock
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.botmode.BotRoutineApprovals
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.isBot
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.service.ChatService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.uuid.Uuid

internal class BotLocalMcp(
    private val scope: CoroutineScope,
    private val settings: SettingsStore,
    private val conversations: ConversationRepository,
    private val chat: ChatService,
    private val authorized: (String) -> Boolean,
) {
    private data class Run(
        val bot: Uuid,
        val conversation: Uuid,
        val job: Job,
        val created: Long,
        val outcome: JsonObject? = null,
        val finished: Long? = null,
    )

    data class Connection(val timeMillis: Long, val operation: String)

    private val _connections = MutableStateFlow<List<Connection>>(emptyList())
    val connections = _connections.asStateFlow()
    private val admission = Mutex()
    private val runs = linkedMapOf<Uuid, Run>()
    private val submissions = ArrayDeque<Long>()

    fun recordConnection(operation: String) {
        val connection = Connection(System.currentTimeMillis(), operation)
        _connections.update { (listOf(connection) + it).take(20) }
    }

    fun bots(): JsonObject = buildJsonObject {
        put("bots", JsonArray(settings.settingsFlow.value.assistants.filter { it.isBot }.map { bot ->
            buildJsonObject {
                put("id", bot.id.toString())
                put("name", bot.name.take(200))
            }
        }))
    }

    suspend fun recent(botId: Uuid): JsonObject {
        bot(botId)
        val items = conversations.getConversationsOfAssistantPage(botId, offset = 0, limit = 20).items
        bot(botId)
        return buildJsonObject {
            put("conversations", JsonArray(items.filter { !it.isDelegatedConversation }.map { conversation ->
                buildJsonObject {
                    put("id", conversation.id.toString())
                    put("title", conversation.title.take(300))
                    put("updatedAt", conversation.updateAt.toString())
                }
            }))
        }
    }

    suspend fun submit(token: String, botId: Uuid, conversationId: Uuid?, message: String): JsonObject =
        admission.withLock {
            val assistant = bot(botId)
            val now = SystemClock.elapsedRealtime()
            prune(now)
            while (submissions.firstOrNull()?.let { now - it >= 60_000 } == true) submissions.removeFirst()
            requireMcp(submissions.size < 10, "rate_limited")
            requireMcp(runs.values.count { !it.job.isCompleted } < 4, "busy")
            requireMcp(runs.size < 100, "run_limit")
            requireMcp(authorized(token), "unauthorized")
            submissions.addLast(now)
            requireMcp(chat.botAvailabilityError(botId, unattended = true) == null, "bot_unavailable")
            val id = Uuid.random()
            val target = conversationId ?: Uuid.random()
            if (conversationId == null) {
                conversations.insertConversation(
                    Conversation.ofId(target, assistantId = botId, newConversation = true)
                        .updateCurrentMessages(assistant.presetMessages),
                )
            } else {
                ownedConversation(botId, conversationId)
                requireMcp(chat.hasBotActionConversation(botId, conversationId), "conversation_not_found")
                requireMcp(!BotRoutineApprovals.isParked(conversationId), "busy")
            }
            requireMcp(authorized(token), "unauthorized")
            val job = chat.startBotScheduledTurn(target, botId, id, message) ?: throw LocalMcpError("busy")
            runs[id] = Run(botId, target, job, now)
            job.invokeOnCompletion {
                scope.launch(Dispatchers.IO) {
                    try {
                        result(id)
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        // A later status request can retry a failed snapshot read.
                    }
                }
            }
            runResult(id, target, "working")
        }

    suspend fun result(id: Uuid): JsonObject = admission.withLock {
        val now = SystemClock.elapsedRealtime()
        prune(now)
        val run = runs[id] ?: throw LocalMcpError("run_not_found")
        bot(run.bot)
        val currentJob = chat.getGenerationJobStateFlow(run.conversation).first()
        val stored = ownedConversation(run.bot, run.conversation)
        val live = chat.getConversationFlow(run.conversation).value
        requireMcp(live.messageNodes.isEmpty() || live.assistantId == run.bot, "conversation_not_found")
        bot(run.bot)
        run.outcome?.let { return@withLock it }
        val messages = if (live.messageNodes.isEmpty()) stored.currentMessages else live.currentMessages
        val anchor = messages.indexOfFirst { it.id == id && it.role == MessageRole.USER }
        val after = if (anchor < 0) emptyList() else messages.drop(anchor + 1)
        val turn = after.takeWhile { it.role != MessageRole.USER }
        if (!run.job.isCompleted || (currentJob != null && turn.size == after.size)) {
            return@withLock runResult(id, run.conversation, "working")
        }
        if (turn.any { message -> message.parts.any { it is UIMessagePart.Tool && it.isPending } }) {
            return@withLock runResult(id, run.conversation, "awaiting_approval")
        }
        val reply = turn.asSequence()
            .filter { it.role == MessageRole.ASSISTANT }
            .flatMap { it.parts.asSequence().filterIsInstance<UIMessagePart.Text>() }
            .joinToString("\n") { it.text }.take(32_000).takeIf { it.isNotBlank() && !run.job.isCancelled }
        val outcome = runResult(id, run.conversation, if (reply == null) "failed" else "completed", reply)
        runs[id] = run.copy(outcome = outcome, finished = now)
        outcome
    }

    private fun prune(now: Long) {
        runs.values.removeAll { run ->
            val retention = if (run.finished == null) 24 * 60 * 60_000L else 30 * 60_000L
            run.job.isCompleted && now - (run.finished ?: run.created) >= retention
        }
    }

    private fun bot(id: Uuid): Assistant =
        settings.settingsFlow.value.assistants.firstOrNull { it.id == id && it.isBot }
            ?: throw LocalMcpError("bot_not_found")

    private suspend fun ownedConversation(bot: Uuid, id: Uuid): Conversation =
        conversations.getConversationById(id)
            ?.takeIf { it.assistantId == bot && !it.isTemporary && !it.isDelegatedConversation }
            ?: throw LocalMcpError("conversation_not_found")

    private fun runResult(id: Uuid, conversation: Uuid, status: String, reply: String? = null) = buildJsonObject {
        put("runId", id.toString())
        put("conversationId", conversation.toString())
        put("status", status)
        if (reply != null) put("reply", reply)
    }
}

internal class LocalMcpError(val code: String) : RuntimeException(code)

internal fun requireMcp(condition: Boolean, code: String) {
    if (!condition) throw LocalMcpError(code)
}
