package com.clma.app.data.ai.compaction.tomc

import com.clma.ai.ui.UIMessage
import com.clma.app.data.ai.ContextCompactionPlanner

/** Owned by one conversation session and used under its compaction mutex. */
internal class TomcConversationIndex {
    private var indexedMessages = emptyList<UIMessage>()
    private var index = TomcAgentCompiler.Index()

    fun compile(messages: List<UIMessage>, query: String, budget: Int): TomcAgentCompiler.Result {
        val prefixUnchanged = indexedMessages.size <= messages.size && indexedMessages.indices.all { i ->
            val previous = indexedMessages[i]
            val next = messages[i]
            previous.id == next.id && previous.role == next.role && previous.parts == next.parts
        }
        if (!prefixUnchanged) {
            index = TomcAgentCompiler.Index()
            indexedMessages = emptyList()
        }
        for (i in indexedMessages.size until messages.size) {
            index.append(ContextCompactionPlanner.tomcSource(messages[i]))
        }
        indexedMessages = messages
        return index.compile(query, budget)
    }
}
