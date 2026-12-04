package com.clma.app.ui.pages.bot

import androidx.navigation3.runtime.NavKey
import com.clma.app.Screen
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantLibrary
import kotlin.uuid.Uuid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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
}
