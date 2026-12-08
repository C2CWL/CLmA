package com.clma.app.data.ai

import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class InterjectionContinuationGuidanceTest {
    @Test
    fun normalRequestsAreUntouched() {
        val history = listOf(UIMessage.user("Initial question"), UIMessage.assistant("Initial reply"))
        assertSame(history, history.withInterjectionContinuationGuidance(emptySet()))
    }

    @Test
    fun continuationPreservesPrefixSavedInputAndToolPair() {
        val initial = UIMessage.user("Start")
        val interjection = UIMessage.user("Quick question")
        val history = listOf(initial, interjection)
        val anchors = setOf(interjection.id)
        val firstRequest = history.withInterjectionContinuationGuidance(anchors)
        val reply = UIMessage.assistant("An answer")
        val withTools = reply.copy(parts = reply.parts + UIMessagePart.Tool(
            toolCallId = "tool-one",
            toolName = "read_note",
            input = "{}",
            output = listOf(UIMessagePart.Text("new information")),
        ))
        val continuation = (history + withTools).withInterjectionContinuationGuidance(anchors)

        assertEquals(firstRequest, continuation.dropLast(1))
        assertSame(initial, firstRequest.first())
        assertSame(withTools, continuation.last())
        assertEquals("Quick question", interjection.toText())
        assertEquals(1, firstRequest.last().parts.size)
        assertTrue(firstRequest.last().toText().startsWith("Quick question\n\n<system-reminder>"))
        assertEquals(interjection.id, firstRequest.last().id)
        assertTrue("if you have already answered it" in firstRequest.last().toText())
        assertTrue("report new findings" in firstRequest.last().toText())
    }

    @Test
    fun missingAnchorsAndSyntheticMessagesDoNotGainGuidance() {
        val oldAnchor = UIMessage.user("old interjection")
        val normal = UIMessage.user("regular")
        val synthetic = UIMessage.user("internal").copy(isSynthetic = true)
        val truncated = listOf(normal, synthetic)
        assertEquals(truncated, truncated.withInterjectionContinuationGuidance(setOf(oldAnchor.id, synthetic.id)))
    }
}
