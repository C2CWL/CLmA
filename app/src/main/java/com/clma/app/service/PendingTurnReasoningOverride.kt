package com.clma.app.service

import com.clma.ai.core.ReasoningLevel

/** Live-session state. Only an approval of a tool from this turn may resume its selected level. */
internal class PendingTurnReasoningOverride {
    private data class Pending(val level: ReasoningLevel, val toolIds: Set<String>)

    private var pending: Pending? = null

    @Synchronized
    fun await(level: ReasoningLevel, toolIds: Set<String>) {
        pending = if (toolIds.isEmpty()) null else Pending(level, toolIds.toSet())
    }

    @Synchronized
    fun clear() {
        pending = null
    }

    @Synchronized
    fun onDecision(toolCallId: String, accepted: Boolean, remaining: Set<String>): ReasoningLevel? {
        val turn = pending ?: return null
        if (toolCallId !in turn.toolIds) {
            if (remaining.none { it in turn.toolIds }) pending = null
            return null
        }

        // A denial returns to the saved default, and succeeding approvals cannot revive it.
        if (!accepted) {
            pending = null
            return null
        }
        if (remaining.isEmpty()) {
            pending = null
            return turn.level
        }
        val ours = turn.toolIds intersect remaining
        pending = if (ours.isEmpty()) null else turn.copy(toolIds = ours)
        return null
    }
}
