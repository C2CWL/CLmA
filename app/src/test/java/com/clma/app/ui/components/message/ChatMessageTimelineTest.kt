package com.clma.app.ui.components.message

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.stampNewAssistantRequest
import kotlinx.datetime.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatMessageTimelineTest {
    private val started = LocalDateTime(2026, 12, 7, 20, 56, 23)
    private val created = LocalDateTime(2026, 12, 7, 20, 56, 26)
    private val ended = LocalDateTime(2026, 12, 7, 20, 58, 14)
    private val assistant = UIMessage(
        role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("Reply")),
        createdAt = created, finishedAt = ended, requestStartedAt = started,
    )

    @Test fun userHasExactlyOneSendTime() {
        val user = UIMessage.user("Hello").copy(createdAt = created, finishedAt = ended)
        assertEquals(
            listOf(MessageTimeEntry(MessageTimeKind.SENT, created)),
            messageTimeline(user, showTimes = true, showEndTime = true, loading = false),
        )
    }

    @Test fun assistantShowsActualRequestStartAndRecordedEnd() {
        assertEquals(
            listOf(MessageTimeEntry(MessageTimeKind.STARTED, started), MessageTimeEntry(MessageTimeKind.FINISHED, ended)),
            messageTimeline(assistant, showTimes = true, showEndTime = true, loading = false),
        )
    }

    @Test fun runningOrDisabledEndShowsOnlyStart() {
        val startOnly = listOf(MessageTimeEntry(MessageTimeKind.STARTED, started))
        assertEquals(startOnly, messageTimeline(assistant, showTimes = true, showEndTime = true, loading = true))
        assertEquals(startOnly, messageTimeline(assistant, showTimes = true, showEndTime = false, loading = false))
        assertEquals(startOnly, messageTimeline(assistant.copy(finishedAt = null), showTimes = true, showEndTime = true, loading = false))
        assertEquals(emptyList<MessageTimeEntry>(), messageTimeline(assistant, showTimes = false, showEndTime = true, loading = false))
    }

    @Test fun legacyDoesNotSubstituteCreatedTimeForRequestStart() {
        assertEquals(
            listOf(MessageTimeEntry(MessageTimeKind.FINISHED, ended)),
            messageTimeline(assistant.copy(requestStartedAt = null), showTimes = true, showEndTime = true, loading = false),
        )
        assertEquals(emptyList<MessageTimeEntry>(), messageTimeline(assistant.copy(parts = emptyList()), true, true, false))
    }

    @Test fun requestCaptureNeverChangesAnExistingAssistantOrUserMessage() {
        val legacyReply = assistant.copy(requestStartedAt = null)
        val user = UIMessage.user("Question")
        assertEquals(started, listOf(user, legacyReply).stampNewAssistantRequest(user, started).last().requestStartedAt)
        assertNull(listOf(legacyReply).stampNewAssistantRequest(legacyReply, started).last().requestStartedAt)
        assertEquals(started, listOf(assistant).stampNewAssistantRequest(assistant, ended).last().requestStartedAt)
        assertNull(listOf(user).stampNewAssistantRequest(null, started).last().requestStartedAt)
    }
}
