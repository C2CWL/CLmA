package com.clma.app.data.botmode

import com.clma.app.data.ai.tools.RetiredChatToolIds
import com.clma.app.data.datastore.BotChannel
import com.clma.app.data.datastore.BotChannelTopic
import com.clma.app.data.datastore.BotWorkingFolder
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantLibrary
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class BotChannelContextTest {
    private val bot = Assistant(name = "Bot A", library = AssistantLibrary.BOT)
    private val teammate = Assistant(name = "Bot B", library = AssistantLibrary.BOT)
    private val classic = Assistant(name = "Classic")
    private val topic = BotChannelTopic(title = "Planning")
    private val shared = BotWorkingFolder("content://folder/shared", "Shared")
    private val channel = BotChannel(
        name = "Project",
        memberAssistantIds = listOf(bot.id, teammate.id, classic.id),
        instructions = "Summarize the decisions.",
        workingFolder = shared,
        topics = listOf(topic),
    )

    @Test
    fun topicIdsPreserveTheMainConversationAndSeparateMembers() {
        assertEquals(channelConversationId(channel.id, bot.id), channelConversationId(channel.id, channel.id, bot.id))
        val named = channelConversationId(channel.id, topic.id, bot.id)
        assertNotEquals(channelConversationId(channel.id, bot.id), named)
        assertNotEquals(channelConversationId(channel.id, topic.id, teammate.id), named)
        assertEquals(topic.id, settings().botTopicContext(bot.id, named)?.topicId)
        assertNull(settings().botTopicContext(teammate.id, named))
        assertNull(settings().botTopicContext(classic.id, channelConversationId(channel.id, topic.id, classic.id)))
    }

    @Test
    fun foldersAreScopedToTheBotAndConversationOrInheritedFromTheChannel() {
        val first = Uuid.random()
        val second = Uuid.random()
        val named = channelConversationId(channel.id, topic.id, bot.id)
        val folderA = BotWorkingFolder("content://folder/a", "A")
        val folderB = BotWorkingFolder("content://folder/b", "B")
        val settings = settings(mapOf(
            botConversationFolderKey(bot.id, first) to folderA,
            botConversationFolderKey(bot.id, second) to folderB,
            botConversationFolderKey(bot.id, named) to folderA,
            botConversationFolderKey(classic.id, first) to folderA,
        ))
        assertEquals(folderA, settings.botWorkingFolder(bot.id, first))
        assertEquals(folderB, settings.botWorkingFolder(bot.id, second))
        assertEquals(shared, settings.botWorkingFolder(bot.id, named))
        assertEquals(shared, settings.botWorkingFolder(teammate.id, channelConversationId(channel.id, teammate.id)))
        assertNull(settings.botWorkingFolder(teammate.id, first))
        assertNull(settings.botWorkingFolder(classic.id, first))
    }

    @Test
    fun contextLoadsOnlyTeammateConversationsInTheSelectedTopic() = runBlocking {
        val requested = mutableListOf<Uuid>()
        val prompt = settings().botWorkingContextPrompt(bot.id, channelConversationId(channel.id, topic.id, bot.id), true) {
            requested += it
            null
        }.orEmpty()
        assertEquals(listOf(channelConversationId(channel.id, topic.id, teammate.id)), requested)
        assertTrue(prompt.contains(channel.instructions))
        assertTrue(prompt.contains(topic.title))
        assertTrue(prompt.contains(RetiredChatToolIds.WORKING_FOLDER))
        assertFalse(prompt.contains(shared.uri))
        val withoutTool = settings().botWorkingContextPrompt(bot.id, channelConversationId(channel.id, bot.id), false) {
            null
        }.orEmpty()
        assertTrue(withoutTool.contains(channel.instructions))
        assertFalse(withoutTool.contains(RetiredChatToolIds.WORKING_FOLDER))
    }

    @Test
    fun folderPathsStayRelativeToTheTree() {
        assertEquals(emptyList<String>(), workingFolderPath(""))
        assertEquals(listOf("notes", "plans.md"), workingFolderPath("notes/plans.md"))
        listOf("../x", "/x", "x//y", "x/./y", "x/../y", "x\\y", "x\u0000y", "x/").forEach {
            assertNull(it, workingFolderPath(it))
        }
    }

    private fun settings(folders: Map<String, BotWorkingFolder> = emptyMap()) = Settings(
        assistants = listOf(bot, teammate, classic),
        displaySetting = DisplaySetting(botChannels = listOf(channel), botConversationFolders = folders),
    )
}
