package com.clma.app.data.datastore

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import com.clma.ai.core.ReasoningLevel
import com.clma.app.data.model.Assistant
import com.clma.app.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class PreferencesStoreTest {
    @Test
    fun `assistant modes default to Agent and round trip independently`() {
        val first = Uuid.random()
        val second = Uuid.random()
        val legacy = JsonInstant.decodeFromString<Settings>("{}")
        assertTrue(legacy.agentModeForNewChat(first))
        val chat = legacy.withAgentMode(first, false)
        assertTrue(chat.agentModeForNewChat(second))
        val updated = chat.withAgentMode(second, false).withAgentMode(first, true)
        val raw = JsonInstant.encodeToString(updated.assistantAgentModes)
        val restored = legacy.copy(assistantAgentModes = decodeAssistantAgentModes(raw))
        assertTrue(restored.agentModeForNewChat(first))
        assertEquals(false, restored.agentModeForNewChat(second))
        assertEquals(updated.assistantAgentModes, restored.assistantAgentModes)
        val backup = JsonInstant.encodeToString(updated)
        val fromBackup = JsonInstant.decodeFromString<Settings>(backup)
        assertEquals(updated.assistantAgentModes, fromBackup.assistantAgentModes)
    }

    @Test
    fun `missing or damaged mode preference falls back to empty`() {
        assertTrue(decodeAssistantAgentModes(null).isEmpty())
        assertTrue(decodeAssistantAgentModes("{").isEmpty())
    }

    @Test
    fun `stale settings snapshot does not replace a newer write`() {
        val current = Settings(settingsRevision = 4, autoCompactionThresholdPercent = 70)
        val stale = Settings(settingsRevision = 3, autoCompactionThresholdPercent = 80)
        val sameGeneration = current.copy(launchCount = current.launchCount + 1)
        val newer = current.copy(settingsRevision = 5, autoCompactionThresholdPercent = 60)

        assertEquals(false, shouldApplySettingsSnapshot(current, stale))
        assertEquals(true, shouldApplySettingsSnapshot(current, sameGeneration))
        assertEquals(true, shouldApplySettingsSnapshot(current, newer))
        assertEquals(true, shouldApplySettingsSnapshot(Settings.dummy(), stale))
    }

    @Test
    fun `compression target defaults to twenty percent of the active context`() {
        val settings = Settings()

        // 128k * 20% = 25_600, inside 4k–64k
        assertEquals(25_600, settings.getContextCompactionTargetTokens(128_000))
    }

    @Test
    fun `compression target uses a safe fallback without model metadata`() {
        val settings = Settings(contextCompactionTargetTokensK = null)

        assertEquals(16_000, settings.getContextCompactionTargetTokens(null))
        assertEquals(16_000, settings.getContextCompactionTargetTokens(0))
    }

    @Test
    fun `compression target respects lower and upper bounds`() {
        val settings = Settings()

        // 8k context * 20% = 1_600, clamped to min 4_000
        assertEquals(4_000, settings.getContextCompactionTargetTokens(8_000))
        // 1,000k context * 20% = 200_000, clamped to max 64_000
        assertEquals(64_000, settings.getContextCompactionTargetTokens(1_000_000))
    }

    @Test
    fun `token threshold supplies context metadata for the default compaction target`() {
        val settings = Settings(
            contextCompactionTargetTokensK = null,
            autoCompactionThresholdMode = AutoCompactionThresholdMode.TOKENS,
            autoCompactionThresholdTokensK = 128,
        )

        assertEquals(128_000, settings.getEffectiveContextLength(null))
        assertEquals(25_600, settings.getContextCompactionTargetTokens(
            settings.getEffectiveContextLength(null),
        ))
    }

    @Test
    fun `explicit compression target overrides the fixed default`() {
        val settings = Settings(contextCompactionTargetTokensK = 30)

        assertEquals(30_000, settings.getContextCompactionTargetTokens(372_000))
    }

    /**
     * Upstream RikkaHub added `MAX` (@SerialName "max") to `ReasoningLevel` on 2026-08-14. An
     * assistant JSON exported by upstream (or by this app after the level was added) carries
     * that literal string, so it MUST decode back to [ReasoningLevel.MAX] instead of failing
     * with an unknown-enum-constant error.
     */
    @Test
    fun `assistant decodes a reasoningLevel of max, as exported by upstream RikkaHub`() {
        val fullJson = JsonInstant.encodeToString(Assistant())
        val withMaxReasoning = JsonObject(
            JsonInstant.parseToJsonElement(fullJson).jsonObject.toMutableMap().apply {
                put("reasoningLevel", JsonPrimitive("max"))
            }
        )

        val decoded = JsonInstant.decodeFromString<Assistant>(withMaxReasoning.toString())

        assertEquals(ReasoningLevel.MAX, decoded.reasoningLevel)
    }
}
