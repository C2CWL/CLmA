package com.clma.app.data.botmode

import com.clma.app.data.assistant.botAssistants
import com.clma.app.data.assistant.mainBot

import com.clma.app.data.datastore.BotUnreadEntry
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantLibrary
import com.clma.app.data.model.isBot
import kotlin.uuid.Uuid

/**
 * Make sure the Bot library is usable: the first time Bot mode runs it creates the main bot;
 * afterwards it repairs a dangling main pointer by pointing at the first bot (or creating a
 * new main bot when the library is empty). Returns this unchanged when nothing is needed.
 */
fun Settings.ensureBotLibrary(newMainBot: () -> Assistant): Settings {
    if (mainBot() != null) return this
    val existing = botAssistants().firstOrNull()
    if (existing != null) {
        return copy(displaySetting = displaySetting.copy(botMainAssistantId = existing.id))
    }
    val created = newMainBot().copy(library = AssistantLibrary.BOT)
    return copy(
        assistants = assistants + created,
        displaySetting = displaySetting.copy(botMainAssistantId = created.id),
    )
}

/** Point the main-bot pointer at [assistantId]; the previous main bot becomes a normal bot. */
fun Settings.withMainBot(assistantId: Uuid): Settings {
    if (assistants.none { it.id == assistantId && it.isBot }) return this
    return copy(
        displaySetting = displaySetting.copy(
            botMainAssistantId = assistantId,
            botHiddenAssistantIds = displaySetting.botHiddenAssistantIds.filterNot { it == assistantId },
        ),
    )
}

fun Settings.isMainBot(assistantId: Uuid): Boolean = mainBot()?.id == assistantId

/** The current main bot may not be deleted; replace it first. */
fun Settings.canDeleteAssistant(assistantId: Uuid): Boolean = !isMainBot(assistantId)

/** Hidden bots that can be restored from Bot manage / settings. */
fun Settings.botsHiddenForManage(): List<Assistant> {
    val hiddenOrder = displaySetting.botHiddenAssistantIds
    val byId = assistants.associateBy { it.id }
    return hiddenOrder.mapNotNull { byId[it] }.filter { it.isBot }
}

fun DisplaySetting.withBotPinned(assistantId: Uuid, pinned: Boolean): DisplaySetting {
    val without = botPinnedAssistantIds.filterNot { it == assistantId }
    return copy(
        botPinnedAssistantIds = if (pinned) listOf(assistantId) + without else without,
    )
}

fun DisplaySetting.withBotHidden(assistantId: Uuid, hidden: Boolean): DisplaySetting {
    val without = botHiddenAssistantIds.filterNot { it == assistantId }
    return copy(
        botHiddenAssistantIds = if (hidden) without + assistantId else without,
    )
}

fun DisplaySetting.isBotPinned(assistantId: Uuid): Boolean =
    botPinnedAssistantIds.contains(assistantId)

fun DisplaySetting.isBotHidden(assistantId: Uuid): Boolean =
    botHiddenAssistantIds.contains(assistantId)

/**
 * Unread for Bot mode: one entry per conversation that finished (or needs attention) while the
 * user was looking at another chat. Badge count = entries for that assistant. Selecting the bot
 * clears every entry for it.
 */
fun DisplaySetting.botUnreadCount(assistantId: Uuid): Int =
    botUnreadEntries.count { it.assistantId == assistantId }

/**
 * Conversation that produced the newest unread badge for this assistant.
 * Marks append to the end of [botUnreadEntries], so the last match is the latest.
 */
fun DisplaySetting.botUnreadConversationId(assistantId: Uuid): Uuid? =
    botUnreadEntries.lastOrNull { it.assistantId == assistantId }?.conversationId

fun DisplaySetting.withBotUnreadMarked(
    conversationId: Uuid,
    assistantId: Uuid,
    maxEntries: Int = 200,
    firstReplyId: Uuid? = null,
): DisplaySetting {
    if (botUnreadEntries.any { it.conversationId == conversationId }) return this
    val next = botUnreadEntries + BotUnreadEntry(conversationId, assistantId, firstReplyId)
    return copy(botUnreadEntries = if (next.size <= maxEntries) next else next.takeLast(maxEntries))
}

fun DisplaySetting.withBotUnreadClearedForAssistant(assistantId: Uuid): DisplaySetting {
    if (botUnreadEntries.none { it.assistantId == assistantId }) return this
    return copy(botUnreadEntries = botUnreadEntries.filterNot { it.assistantId == assistantId })
}

fun DisplaySetting.withBotUnreadClearedConversation(conversationId: Uuid): DisplaySetting {
    if (botUnreadEntries.none { it.conversationId == conversationId }) return this
    return copy(botUnreadEntries = botUnreadEntries.filterNot { it.conversationId == conversationId })
}
