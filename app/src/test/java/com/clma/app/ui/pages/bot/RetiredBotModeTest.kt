package com.clma.app.ui.pages.bot

import com.clma.app.ui.context.reconcileClassicRootStack

import androidx.navigation3.runtime.NavKey
import com.clma.app.Screen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class RetiredBotModeTest {
    @Test
    fun `retired package contains only persisted worker shims`() {
        val appSources = listOf("src/main/java", "app/src/main/java").map(::File).firstOrNull { it.isDirectory }
        assumeTrue("app sources unavailable", appSources != null)
        val retired = File(requireNotNull(appSources), "com/clma/app/data/botmode")
        val sources = retired.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertEquals(
            setOf("actions/BotWaits.kt", "board/BotBoardWorker.kt", "memory/BotMemoryWorker.kt", "routine/CheckBackDelivery.kt"),
            sources.map { it.relativeTo(retired).invariantSeparatorsPath }.toSet(),
        )
        assertTrue(sources.all { "override suspend fun doWork(): Result = Result.success()" in it.readText() })
    }

    @Test
    fun `new classic navigation starts with no restored keys`() {
        val stack = mutableListOf<NavKey>()
        reconcileClassicRootStack(stack, useHomeAsStartPage = false) { Screen.Chat("classic") }
        assertEquals(listOf(Screen.Chat("classic")), stack)
    }

    @Test
    fun `new navigation honors the home preference`() {
        val stack = mutableListOf<NavKey>()
        reconcileClassicRootStack(stack, useHomeAsStartPage = true) { Screen.Chat("classic") }
        assertEquals(listOf(Screen.Home), stack)
    }

    @Test
    fun `normal conversation and its navigation destinations are unchanged`() {
        val previous = listOf<NavKey>(Screen.Chat("classic"), Screen.Setting)
        val stack = previous.toMutableList()
        reconcileClassicRootStack(stack, useHomeAsStartPage = false) { error("chat already present") }
        assertEquals(previous, stack)
    }
}
