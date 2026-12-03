package com.clma.app.data.ai.privacy

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Process-local display data. Never attached to messages, wire requests or execution state. */
internal class ChatContactAliases {
    private val byConversation = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())

    fun observe(conversation: String) = byConversation.map { it[conversation].orEmpty() }.distinctUntilChanged()

    @Synchronized
    fun record(
        conversation: String,
        aliases: Map<String, String>,
    ) {
        if (aliases.isEmpty()) return
        val copy = byConversation.value.toMutableMap()
        val merged = copy.remove(conversation).orEmpty() + aliases
        copy[conversation] =
            merged.entries
                .toList()
                .takeLast(512)
                .associate { it.key to it.value }
        if (copy.size > 16) copy.remove(copy.keys.first())
        byConversation.value = copy
    }
}

private val chatTokenKinds = chatRestorableMaskCategories.joinToString("|")
internal val chatContactToken = Regex("""\[CLMA_(?:$chatTokenKinds)_[a-f0-9]{24}]""")
