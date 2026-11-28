// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/room-queue.ts, server/host/room-jobs.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.queue

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal enum class ChannelTurnStatus { WAITING, RUNNING, APPROVAL, TIMED_OUT, FAILED, SENT }

internal data class ChannelQueueEntry(
    val channelId: Uuid,
    val text: String,
    val id: Uuid = Uuid.random(),
    val active: Boolean = false,
    val finished: Boolean = false,
    val responders: Map<Uuid, ChannelTurnStatus> = emptyMap(),
    val topicId: Uuid = channelId,
)

internal class ChannelQueue(
    private val scope: CoroutineScope,
    private val runRound: suspend (ChannelQueueEntry) -> Unit,
    private val onError: (Exception) -> Unit,
) {
    private val workers = mutableMapOf<Uuid, Job>()
    private val pending = MutableStateFlow<List<ChannelQueueEntry>>(emptyList())
    private val completed = MutableStateFlow<Map<Uuid, ChannelQueueEntry>>(emptyMap())
    val entries = pending.asStateFlow()
    val lastRound = completed.asStateFlow()

    @Synchronized
    fun enqueue(channelId: Uuid, text: String, topicId: Uuid = channelId) {
        if (text.isBlank()) return
        pending.value += ChannelQueueEntry(channelId, text.trim(), topicId = topicId)
        if (channelId !in workers) {
            val worker = scope.launch(start = CoroutineStart.LAZY) { drain(channelId) }
            workers[channelId] = worker
            worker.start()
        }
    }

    @Synchronized
    fun remove(channelId: Uuid, id: Uuid) {
        pending.value = pending.value.filterNot { it.channelId == channelId && it.id == id && !it.active }
    }

    @Synchronized
    fun moveNext(channelId: Uuid, id: Uuid) {
        val entries = pending.value
        val target = entries.find { it.channelId == channelId && it.id == id && !it.active } ?: return
        val first = entries.indexOfFirst { it.channelId == channelId && !it.active }
        pending.value = entries.toMutableList().apply {
            remove(target)
            add(first, target)
        }
    }

    @Synchronized
    fun clear(channelId: Uuid) {
        pending.value = pending.value.filterNot { it.channelId == channelId }
        completed.value -= channelId
        workers.remove(channelId)?.cancel()
    }

    @Synchronized
    fun update(round: ChannelQueueEntry, responders: Map<Uuid, ChannelTurnStatus>) {
        pending.value = pending.value.map { if (it.id == round.id) it.copy(responders = responders.toMap()) else it }
    }

    @Synchronized
    fun updateMember(round: ChannelQueueEntry, member: Uuid, status: ChannelTurnStatus) {
        pending.value = pending.value.map {
            if (it.id == round.id) it.copy(responders = it.responders + (member to status)) else it
        }
    }

    @Synchronized
    private fun next(channelId: Uuid, worker: Job): ChannelQueueEntry? {
        if (workers[channelId] !== worker || !worker.isActive) return null
        val round = pending.value.firstOrNull { it.channelId == channelId }?.copy(active = true)
        if (round == null) workers.remove(channelId)
        else pending.value = pending.value.map { if (it.id == round.id) round else it }
        return round
    }

    private suspend fun drain(channelId: Uuid) {
        val worker = checkNotNull(currentCoroutineContext()[Job])
        while (true) {
            val round = next(channelId, worker) ?: return
            try {
                runRound(round)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            } finally {
                synchronized(this) {
                    pending.value.find { it.id == round.id }?.let { completed.value += channelId to it.copy(active = false, finished = true) }
                    pending.value = pending.value.filterNot { it.id == round.id }
                }
            }
        }
    }
}
