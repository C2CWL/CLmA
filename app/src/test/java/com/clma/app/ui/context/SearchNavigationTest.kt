package com.clma.app.ui.context

import androidx.navigation3.runtime.NavKey
import com.clma.app.Screen
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchNavigationTest {
    @Test
    fun repeatedOpenOnTopDoesNotPushAnotherSearch() {
        val stack = mutableListOf<NavKey>(Screen.Home)
        val nav = Navigator(stack)
        repeat(4) { nav.navigate(Screen.SettingsSearch) }
        assertEquals(listOf(Screen.Home, Screen.SettingsSearch), stack)
        nav.popBackStack()
        assertEquals(listOf(Screen.Home), stack)
    }

    @Test
    fun reopeningSearchFromAResultKeepsTheResultButNotThePreviousSearchPage() {
        val result = Screen.Setting
        val stack = mutableListOf<NavKey>(Screen.Home, Screen.SettingsSearch, result)
        val nav = Navigator(stack)
        nav.navigate(Screen.SettingsSearch)
        assertEquals(listOf(Screen.Home, result, Screen.SettingsSearch), stack)
        nav.popBackStack()
        assertEquals(listOf(Screen.Home, result), stack)
    }

    @Test
    fun restoredStackKeepsNewestSettingsSearchAndLeavesOtherRoutesAlone() {
        val first = Screen.Chat("first")
        val stack = mutableListOf<NavKey>(
            first, Screen.MessageSearch, Screen.SettingsSearch, Screen.Setting,
            Screen.SettingsSearch,
        )
        val expected = listOf(first, Screen.MessageSearch, Screen.Setting, Screen.SettingsSearch)
        assertEquals(expected, withoutDuplicateSettingsSearch(stack))
        removeDuplicateSettingsSearch(stack)
        assertEquals(expected, stack)
    }
}
