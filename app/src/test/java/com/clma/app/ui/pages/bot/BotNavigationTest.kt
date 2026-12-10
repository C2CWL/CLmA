package com.clma.app.ui.pages.bot

import com.clma.app.ui.context.initialRootStack
import com.clma.app.ui.context.libraryGuardedStack
import com.clma.app.ui.context.reconcileClassicRootStack

import androidx.navigation3.runtime.NavKey
import com.clma.app.Screen
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantLibrary
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BotNavigationTest {
    @Test
    fun `home preference and classic deep links still behave as before`() {
        assertEquals(listOf<NavKey>(Screen.Home), initialRootStack(listOf("c1"), null, true))
        assertEquals(listOf<NavKey>(Screen.Chat("deep")), initialRootStack(listOf("deep"), "deep", true))
    }

    @Test
    fun `reconcile switches home preference while preserving secondary pages`() {
        val stack = mutableListOf<NavKey>(Screen.Chat("c1"), Screen.Setting)
        reconcileClassicRootStack(stack, true) { Screen.Chat("new") }
        assertEquals(listOf<NavKey>(Screen.Home, Screen.Setting), stack)
        reconcileClassicRootStack(stack, false) { Screen.Chat("new") }
        assertEquals(listOf<NavKey>(Screen.Chat("new"), Screen.Setting), stack)
    }

    @Test
    fun `stale Bot chat stored as a classic route cannot open`() {
        val bot = Assistant(id = Uuid.random(), library = AssistantLibrary.BOT)
        val settings = Settings(assistants = listOf(bot))
        val stack = listOf<NavKey>(Screen.Chat("archived"), Screen.Setting)
        assertEquals(
            listOf<NavKey>(Screen.Chat("new"), Screen.Setting),
            libraryGuardedStack(stack, settings, mapOf("archived" to bot.id)) { Screen.Chat("new") },
        )
        assertSame(stack, libraryGuardedStack(stack, settings, emptyMap()) { error("already guarded") })
    }

    @Test
    fun freshRootSkipsTheLookupOnlyOnceAndNeverTrustsTheLink() {
        val stack = initialRootStack(listOf("new", "linked"), "linked", freshChatId = "new")
        val fresh = stack[0] as Screen.Chat
        val linked = stack[1] as Screen.Chat
        assertFalse(linked.claimFreshEntry())
        assertTrue(fresh.claimFreshEntry())
        assertFalse(fresh.claimFreshEntry())
        val coincident = initialRootStack(listOf("linked"), "linked", freshChatId = "linked")
        assertFalse((coincident.single() as Screen.Chat).claimFreshEntry())
    }

    @Test
    fun freshRouteCreditDoesNotSurviveCopyOrSavedState() {
        val fresh = Screen.Chat("new", text = "prefill", isTemporary = true).markFreshEntry()
        val saved = Json.encodeToString(Screen.Chat.serializer(), fresh)
        val restored = Json.decodeFromString(Screen.Chat.serializer(), saved)
        assertEquals(fresh, restored)
        assertFalse(restored.claimFreshEntry())
        assertFalse(fresh.copy().claimFreshEntry())
        assertTrue(fresh.claimFreshEntry())
    }

}
