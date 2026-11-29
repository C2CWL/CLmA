package com.clma.app.data.botmode.threads

import com.clma.app.data.model.Conversation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.uuid.Uuid

class BotThreadStateTest {
    private val bot = Uuid.random()
    private val otherBot = Uuid.random()

    @Test
    fun mainPrefersHumanTopicAndHonorsAnExplicitChoice() {
        val opened = conversation(1)
        val human = conversation(2)
        val state = BotThreadState(
            threads = mapOf(opened.id.toString() to BotThreadMetadata(bot.toString(), openedByBot = true)),
        )
        val topics = listOf(human, opened)
        assertEquals(human, state.mainThread(bot, topics))
        assertEquals(opened, state.copy(main = mapOf(bot.toString() to opened.id.toString())).mainThread(bot, topics))
    }

    @Test
    fun archiveAndOwnershipExcludeTopicsFromMainSelectionAndNotes() {
        val archived = conversation(1)
        val scheduled = conversation(2).copy(title = "[Scheduled] Daily")
        val foreign = conversation(3).copy(assistantId = otherBot)
        val state = BotThreadState(
            threads = mapOf(archived.id.toString() to BotThreadMetadata(bot.toString(), archivedAt = 1, notes = "Private")),
            main = mapOf(bot.toString() to archived.id.toString()),
        )
        assertNull(state.mainThread(bot, listOf(archived, scheduled, foreign)))
        assertNull(state.metadata(otherBot, archived.id))
        assertNull(state.metadata(bot, scheduled.id))
        assertEquals("Private", state.metadata(bot, archived.id)?.notes)
    }

    @Test
    fun retentionRequiresAValidOptInAndUsesArchiveTime() {
        val day = 86_400_000L
        assertFalse(archiveExpired(null, 1, day))
        assertFalse(archiveExpired(0, null, day))
        assertFalse(archiveExpired(0, 0, day))
        assertFalse(archiveExpired(1, 1, day))
        assertTrue(archiveExpired(1, 1, day + 1))
    }

    @Test
    fun noteLimitsCountUtf8BytesAndLines() {
        assertTrue(threadNotesFit("字".repeat(4_000)))
        assertFalse(threadNotesFit("字".repeat(4_001)))
        assertTrue(threadNotesFit(List(100) { "a" }.joinToString("\n")))
        assertFalse(threadNotesFit(List(101) { "a" }.joinToString("\n")))
    }

    private fun conversation(createdAt: Long) = Conversation(
        assistantId = bot,
        messageNodes = emptyList(),
        createAt = Instant.ofEpochMilli(createdAt),
    )
}
