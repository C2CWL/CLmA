package com.clma.app.ui.pages.bot

import com.clma.app.ui.context.reconcileClassicRootStack

import androidx.navigation3.runtime.NavKey
import com.clma.app.Screen
import org.junit.Assert.assertEquals
import org.junit.Test

class RetiredBotModeTest {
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
