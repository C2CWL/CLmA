package com.clma.app.data.assistant



import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantLibrary
import com.clma.app.data.model.isBot
import com.clma.app.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class AssistantLibraryCompatibilityTest {

    private val classic = Assistant(id = Uuid.parse("11111111-1111-1111-1111-111111111111"), name = "Classic")
    private val botA = Assistant(id = Uuid.parse("22222222-2222-2222-2222-222222222222"), name = "A", library = AssistantLibrary.BOT)
    private val botB = Assistant(id = Uuid.parse("33333333-3333-3333-3333-333333333333"), name = "B", library = AssistantLibrary.BOT)

    @Test
    fun `old assistants decode as classic and classic stays byte-identical`() {
        val oldJson = """{"id":"${classic.id}","name":"Classic"}"""
        val decoded = JsonInstant.decodeFromString(Assistant.serializer(), oldJson)
        assertEquals(AssistantLibrary.CLASSIC, decoded.library)
        assertFalse(JsonInstant.encodeToString(Assistant.serializer(), classic).contains("\"library\""))
        val botJson = JsonInstant.encodeToString(Assistant.serializer(), botA)
        assertTrue(botJson.contains("\"library\":\"bot\""))
        assertTrue(JsonInstant.decodeFromString(Assistant.serializer(), botJson).isBot)
    }

    @Test
    fun `libraries are separate`() {
        val s = Settings(assistants = listOf(classic, botA, botB))
        assertEquals(listOf(classic), s.classicAssistants())
        assertEquals(listOf(botA, botB), s.botAssistants())
        assertTrue(s.botsForContactList().none { it.id == classic.id })
    }

    @Test
    fun `current assistant follows the active library`() {
        val s = Settings(
            assistants = listOf(classic, botA),
            assistantId = botA.id,
            displaySetting = DisplaySetting(botMainAssistantId = botA.id),
        )
        assertSame(s, s.withAssistantInLibrary(botMode = true))
        assertEquals(classic.id, s.withAssistantInLibrary(botMode = false).assistantId)
        assertEquals(botA.id, s.copy(assistantId = classic.id).withAssistantInLibrary(botMode = true).assistantId)
        assertNull(Settings(assistants = listOf(classic)).mainBot())
    }
}
