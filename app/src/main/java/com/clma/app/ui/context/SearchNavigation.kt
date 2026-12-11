package com.clma.app.ui.context

import androidx.navigation3.runtime.NavKey
import com.clma.app.Screen

/** Reopening from a result leaves that page underneath without keeping a second search entry. */
internal fun openSettingsSearch(stack: MutableList<NavKey>) {
    if (stack.lastOrNull() == Screen.SettingsSearch) {
        removeDuplicateSettingsSearch(stack)
        return
    }
    stack.removeAll { it == Screen.SettingsSearch }
    stack.add(Screen.SettingsSearch)
}

/** Before rendering an old saved stack, keep only its newest settings search entry. */
internal fun withoutDuplicateSettingsSearch(stack: List<NavKey>): List<NavKey> {
    val newest = stack.lastIndexOf(Screen.SettingsSearch)
    return if (newest < 0 || stack.indexOf(Screen.SettingsSearch) == newest) stack
    else stack.filterIndexed { index, route -> route != Screen.SettingsSearch || index == newest }
}

internal fun removeDuplicateSettingsSearch(stack: MutableList<NavKey>) {
    val newest = stack.lastIndexOf(Screen.SettingsSearch)
    for (index in newest - 1 downTo 0) {
        if (stack[index] == Screen.SettingsSearch) stack.removeAt(index)
    }
}
