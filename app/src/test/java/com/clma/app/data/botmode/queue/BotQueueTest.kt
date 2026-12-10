package com.clma.app.data.botmode.queue

import com.clma.app.data.datastore.ChannelResponder

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class BotQueueTest {
    @Test
    fun capacityChangesAndCancellationUnblockWaitingThreads() = runTest {
        val gate = BotThreadGate()
        val bot = Uuid.random()
        val thread = Uuid.random()
        val limits = MutableStateFlow(1)
        val release = CompletableDeferred<Unit>()
        val started = mutableListOf<String>()
        launch { gate.run(bot, thread, limits) { started += "first"; release.await() } }
        runCurrent()
        val duplicate = launch { gate.run(bot, thread, limits) { started += "duplicate" } }
        launch { gate.run(bot, Uuid.random(), limits) { started += "second" } }
        launch { gate.run(Uuid.random(), thread, limits) { started += "other bot" } }
        runCurrent()
        assertEquals(listOf("first", "other bot"), started)
        limits.value = 2
        runCurrent()
        assertEquals(listOf("first", "other bot", "second"), started)
        duplicate.cancel()
        val next = launch { gate.run(bot, thread, limits) { started += "next" } }
        runCurrent()
        assertEquals(listOf("first", "other bot", "second"), started)
        release.complete(Unit)
        next.join()
        assertEquals(listOf("first", "other bot", "second", "next"), started)
    }

    @Test
    fun channelRunsReorderedRoundsAndDropsRemovedOnes() = runTest {
        val channel = Uuid.random()
        val release = CompletableDeferred<Unit>()
        val started = mutableListOf<String>()
        val queue = ChannelQueue(this, { round ->
            started += round.text
            if (round.text == "running") release.await()
        }, { throw it })
        listOf("running", "first", "remove", "move").forEach { queue.enqueue(channel, it) }
        runCurrent()
        val entries = queue.entries.value.associateBy { it.text }
        queue.moveNext(channel, entries.getValue("move").id)
        queue.remove(channel, entries.getValue("remove").id)
        queue.remove(channel, entries.getValue("running").id)
        release.complete(Unit)
        runCurrent()
        assertEquals(listOf("running", "move", "first"), started)
        assertEquals(emptyList<ChannelQueueEntry>(), queue.entries.value)
        assertEquals("first", queue.lastRound.value[channel]?.text)
    }

    @Test
    fun clearedChannelCanImmediatelyQueueNewWork() = runTest {
        val channel = Uuid.random()
        val queue = ChannelQueue(this, { round ->
            if (round.text == "running") delay(Long.MAX_VALUE)
        }, { throw it })
        queue.enqueue(channel, "running")
        queue.enqueue(channel, "discard")
        runCurrent()
        queue.clear(channel)
        queue.enqueue(channel, "new")
        runCurrent()
        assertEquals(emptyList<ChannelQueueEntry>(), queue.entries.value)
        assertEquals("new", queue.lastRound.value[channel]?.text)
    }

    @Test
    fun routingHonorsMentionsAndFallsBackToLeadOnTimeout() = runTest {
        val first = Uuid.random()
        val lead = Uuid.random()
        val members = listOf(first, lead)
        assertEquals(listOf(first), selectChannelResponders(
            members, listOf(first), ChannelResponder.LEAD, lead, decide = { error("unexpected routing") },
        ))
        assertEquals(listOf(lead), selectChannelResponders(
            members, emptyList(), ChannelResponder.AUTO, lead,
            decide = { delay(100); 1 }, routingTimeoutMs = 10,
        ))
        assertEquals(members, selectChannelResponders(
            members, emptyList(), ChannelResponder.EVERYONE, lead, decide = { error("unexpected routing") },
        ))
        assertEquals(1, parseChannelChoice("1 0.9", members.size))
        assertEquals(null, parseChannelChoice("1 0.4", members.size))
    }
}
