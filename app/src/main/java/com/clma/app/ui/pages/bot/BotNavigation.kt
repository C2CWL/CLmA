package com.clma.app.ui.pages.bot

import androidx.navigation3.runtime.NavKey
import com.clma.app.Screen
import com.clma.app.data.botmode.isBotAssistantId
import com.clma.app.data.datastore.Settings
import kotlin.uuid.Uuid

fun initialRootStack(
    chatIds: List<String>,
    deepLinkConversationId: String?,
    useHomeAsStartPage: Boolean = false,
    freshChatId: String? = null,
): List<NavKey> = if (useHomeAsStartPage && deepLinkConversationId == null) {
    listOf(Screen.Home)
} else {
    chatIds.map { id -> Screen.Chat(id).let { if (id == freshChatId && id != deepLinkConversationId) it.markFreshEntry() else it } }
}

fun resetStackTo(stack: MutableList<NavKey>, screen: NavKey) {
    stack.clear()
    stack.add(screen)
}

fun isStackResetTo(stack: List<NavKey>, screen: NavKey): Boolean = stack == listOf(screen)

fun NavKey.routeConversationId(): String? = (this as? Screen.Chat)?.id

/** Never reopen a historic Bot conversation in the ordinary chat renderer. */
fun libraryGuardedStack(
    stack: List<NavKey>,
    settings: Settings,
    owners: Map<String, Uuid?>,
    newChat: () -> Screen.Chat,
): List<NavKey> {
    val guarded = stack.filterNot { key ->
        key.routeConversationId()?.let(owners::get)?.let(settings::isBotAssistantId) == true
    }
    if (guarded.size == stack.size) return stack
    if (guarded.firstOrNull() !is Screen.Chat && guarded.firstOrNull() != Screen.Home) {
        return listOf(newChat()) + guarded
    }
    return guarded
}

/** Reconcile the normal chat and home starts without discarding secondary pages. */
fun reconcileClassicRootStack(
    stack: MutableList<NavKey>,
    useHomeAsStartPage: Boolean,
    newChat: () -> Screen.Chat,
) {
    when {
        useHomeAsStartPage && stack.firstOrNull() != Screen.Home -> {
            while (stack.firstOrNull() is Screen.Chat) stack.removeAt(0)
            stack.add(0, Screen.Home)
        }
        !useHomeAsStartPage && stack.firstOrNull() == Screen.Home -> {
            stack.removeAt(0)
            if (stack.firstOrNull() !is Screen.Chat) stack.add(0, newChat())
        }
        stack.isEmpty() -> stack.add(newChat())
    }
}
