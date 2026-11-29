package com.clma.app.data.botmode.inbox

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxTimingTest {
    private val activity = InboxActivity(100, "node:0", listOf("question"))

    @Test
    fun timedSnoozeExpiresAtDeadline() {
        val snooze = InboxSnooze("bot", 200, activity)
        assertTrue(snooze.isActive(199, activity.copy(lastNode = "new:0")))
        assertFalse(snooze.isActive(200, activity))
    }

    @Test
    fun activitySnoozeWakesForBranchChangeOrSettledCard() {
        val snooze = InboxSnooze("bot", null, activity)
        assertTrue(snooze.isActive(1000, activity.copy()))
        assertFalse(snooze.isActive(1000, activity.copy(lastNode = "node:1")))
        assertFalse(snooze.isActive(1000, activity.copy(pendingIds = emptyList())))
        assertFalse(snooze.isActive(1000, activity.copy(updatedAt = 101)))
    }

    @Test
    fun userWaitSettlesAfterANewUserMessage() {
        val wait = PersonFollowUp("wait", "bot", "User", "Feedback", 200, "original")
        assertTrue(wait.isWaiting("original"))
        assertFalse(wait.isWaiting("reply"))
    }

    @Test
    fun otherPersonWaitSurvivesNewUserMessageAndReminder() {
        val wait = PersonFollowUp("wait", "bot", "Alex", "Feedback", 200, null, reminded = true)
        assertTrue(wait.isWaiting("reply"))
    }
}
