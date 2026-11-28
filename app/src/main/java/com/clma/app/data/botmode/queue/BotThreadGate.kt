// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/bot-thread-limits.ts, server/host/queued-reason.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.queue

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

internal const val DEFAULT_BOT_THREADS = 3
internal val BOT_THREAD_LIMITS = 1..16

/** FIFO per Bot, skipping requests whose own thread is still occupied. */
internal class BotThreadGate {
    private class Request(val bot: Uuid, val thread: Uuid)

    private val lock = Any()
    private val revision = MutableStateFlow(0L)
    private val waiting = mutableListOf<Request>()
    private val running = mutableSetOf<Request>()

    suspend fun <T> run(
        bot: Uuid,
        thread: Uuid,
        limits: Flow<Int>,
        block: suspend () -> T,
    ): T {
        val request = Request(bot, thread)
        synchronized(lock) {
            waiting += request
            revision.value++
        }
        try {
            combine(revision, limits) { _, limit ->
                synchronized(lock) {
                    val occupied = running.filter { it.bot == bot }.mapTo(mutableSetOf()) { it.thread }
                    val next = waiting.firstOrNull { it.bot == bot && it.thread !in occupied }
                    if (next !== request || occupied.size >= limit.coerceIn(BOT_THREAD_LIMITS)) {
                        false
                    } else {
                        waiting.remove(request)
                        running.add(request)
                        revision.value++
                        true
                    }
                }
            }.first { it }
            return block()
        } finally {
            synchronized(lock) {
                waiting.remove(request)
                running.remove(request)
                revision.value++
            }
        }
    }
}
