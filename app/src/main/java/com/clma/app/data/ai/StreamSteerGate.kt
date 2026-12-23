package com.clma.app.data.ai

import com.clma.ai.ui.StreamChunk

/** One per model step. The collector and silence watchdog must agree on who won
 * the race between the first visible text and an interjection. Never drain here:
 * a deferred message stays undoable until the next request. */
internal class StreamSteerGate(private val hasPendingSteer: () -> Boolean) {
    private var textStarted = false
    private var interrupted = false

    @Synchronized
    fun shouldInterrupt(chunk: StreamChunk? = null): Boolean {
        if (textStarted) return false
        if (!interrupted && hasPendingSteer()) interrupted = true
        if (!interrupted && chunk is StreamChunk.TextDelta && chunk.text.isNotBlank()) {
            textStarted = true
        }
        return interrupted
    }
}
