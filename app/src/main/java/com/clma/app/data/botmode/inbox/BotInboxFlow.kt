// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/routes/inbox.ts, server/host/person-inbox.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.inbox

import com.clma.app.data.botmode.isBotVisibleTopic
import com.clma.app.data.model.Conversation
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.service.ChatService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
internal fun observeInboxThreads(
    assistantId: Uuid,
    repository: ConversationRepository,
    chatService: ChatService,
) = flow {
    var cached = emptyMap<Uuid, Pair<Conversation, InboxThread>>()
    val summaries = repository.getConversationsOfAssistant(assistantId)
    val live = chatService.observeLiveInboxThreads(assistantId)
    val liveIds = live.map { threads -> threads.mapTo(hashSetOf()) { it.id } }.distinctUntilChanged()
    val savedThreads = combine(summaries.distinctUntilChanged(), liveIds) { saved, ids ->
        saved.filterNot { it.id in ids }
    }.distinctUntilChanged().mapLatest { saved ->
        val next = saved.filter(::isBotVisibleTopic).mapNotNull { summary ->
            val previous = cached[summary.id]
            val thread = if (previous?.first == summary) previous.second else
                repository.getConversationById(summary.id)?.takeIf { it.assistantId == assistantId }
                    ?.toInboxThread(running = false)
            thread?.let { summary.id to (summary to it) }
        }.toMap()
        cached = next
        next.values.map { it.second }
    }
    combine(savedThreads, live) { saved, active ->
        val activeIds = active.mapTo(hashSetOf()) { it.id }
        (saved.filterNot { it.id in activeIds } + active).sortedByDescending { it.updatedAt }
    }.collect { emit(it) }
}.distinctUntilChanged().flowOn(Dispatchers.IO)
