package com.clma.app.data.botmode

import com.clma.app.data.assistant.botAssistants
import com.clma.app.data.assistant.classicAssistants
import com.clma.app.data.assistant.mainBot

import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantLibrary
import com.clma.app.data.model.isBot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class BotAssistantMigrationTest {
    private val classic = Assistant(id = Uuid.parse("11111111-1111-1111-1111-111111111111"), name = "Classic")
    private val main = Assistant(
        id = Uuid.parse("22222222-2222-2222-2222-222222222222"),
        name = "Main",
        library = AssistantLibrary.BOT,
    )

    @Test
    fun `migration setup creates a main bot once and activates bot mode`() {
        val next = Settings(assistants = listOf(classic))
            .withBotMigrationEnabled { Assistant(name = "Main", systemPrompt = "prompt", enableMemory = true) }
        val created = next.mainBot()!!

        assertTrue(next.displaySetting.botModeEnabled)
        assertTrue(created.isBot)
        assertEquals(created.id, next.assistantId)
        assertEquals(listOf(classic), next.classicAssistants())
        // Idempotent: the main bot already exists, so no second one is created.
        val again = next.withBotMigrationEnabled { error("main bot already exists") }
        assertEquals(1, again.botAssistants().size)
        assertEquals(created.id, again.mainBot()?.id)
    }

    @Test
    fun `migration setup reuses the current main bot`() {
        val next = Settings(
            assistants = listOf(classic, main),
            displaySetting = DisplaySetting(botMainAssistantId = main.id),
        ).withBotMigrationEnabled { error("must reuse the existing main bot") }

        assertEquals(main.id, next.mainBot()?.id)
        assertEquals(main.id, next.assistantId)
        assertTrue(next.displaySetting.botModeEnabled)
        assertFalse(next.assistants.any { it.id == classic.id && it.isBot })
    }

    @Test
    fun `task prompt carries the assistant id and the new-bot rules`() {
        val template = "Migrate %1\$s (id %2\$s). Read %2\$s with bot_read_assistant; " +
            "use bot_create, not bot_update_prompt; approval required."
        val prompt = BotAssistantMigration.taskPrompt("  Translator  ", "abc-123", template)

        assertEquals(
            "Migrate Translator (id abc-123). Read abc-123 with bot_read_assistant; " +
                "use bot_create, not bot_update_prompt; approval required.",
            prompt,
        )
        assertTrue(prompt.contains("abc-123"))
        assertTrue(prompt.contains("bot_create"))
        assertTrue(prompt.contains("not bot_update_prompt"))
    }

    @Test
    fun `conversation topic keeps long assistant names bounded`() {
        val template = "[Migration] %1\$s"
        assertEquals(
            "[Migration] " + "x".repeat(40),
            BotAssistantMigration.conversationTitle("x".repeat(120), template),
        )
        assertEquals(
            "[Migration] Unnamed",
            BotAssistantMigration.conversationTitle("   ", template),
        )
    }
}
