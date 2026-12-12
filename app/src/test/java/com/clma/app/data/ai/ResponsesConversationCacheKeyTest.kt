package com.clma.app.data.ai

import com.clma.ai.provider.ProviderSetting
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.uuid.Uuid

class ResponsesConversationCacheKeyTest {
    private val relay = ProviderSetting.OpenAI(baseUrl = "https://relay.example/v1", useResponseApi = true)
    private val classic = Assistant(name = "Classic")
    private val bot = Assistant(name = "Bot", library = AssistantLibrary.BOT)
    private val id = Uuid.parse("44444444-4444-4444-4444-444444444444")

    @Test
    fun `Responses uses the same UUID as the session header across requests`() {
        val key = ConversationGenerationPolicy.promptCacheKey(classic, relay, id)
        assertEquals(id.toString(), key)
        assertEquals(key, ConversationGenerationPolicy.promptCacheKey(classic, relay.copy(), id))
        assertEquals(key, ConversationGenerationPolicy.promptCacheKey(bot, relay, id))
        assertNotEquals(key, ConversationGenerationPolicy.promptCacheKey(classic, relay, Uuid.random()))
    }

    @Test
    fun `no automatic relay key for Chat Completions or disabled or missing sessions`() {
        assertNull(ConversationGenerationPolicy.promptCacheKey(classic, relay.copy(useResponseApi = false), id))
        assertNull(ConversationGenerationPolicy.promptCacheKey(classic, relay.copy(promptCaching = false), id))
        assertNull(ConversationGenerationPolicy.promptCacheKey(classic, relay, null))
        assertNull(ConversationGenerationPolicy.promptCacheKey(classic, ProviderSetting.Claude(), id))
    }

    @Test
    fun `official Responses keeps existing cost saving bot keys`() {
        val official = ProviderSetting.OpenAI(useResponseApi = true)
        assertEquals(id.toString(), ConversationGenerationPolicy.promptCacheKey(classic, official, id))
        assertEquals("clma-bot:$id", ConversationGenerationPolicy.promptCacheKey(bot, official, id))
    }
}
