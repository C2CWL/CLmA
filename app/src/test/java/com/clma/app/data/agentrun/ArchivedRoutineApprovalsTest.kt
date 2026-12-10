package com.clma.app.data.agentrun

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchivedRoutineApprovalsTest {
    @Test
    fun onlyUnexpiredWaitingLedgerEntriesAreProtected() {
        val records = ArchivedRoutineApprovals.decode(
            """[{"ledgerId":"waiting","jobId":"old-job","parkedAtMs":10,"expiresAtMs":100},
                {"ledgerId":"resuming","parkedAtMs":10,"expiresAtMs":100,"resuming":true},
                {"ledgerId":"future","parkedAtMs":90,"expiresAtMs":100},
                {"parkedAtMs":10,"expiresAtMs":100}]""",
        )
        assertTrue(records.isWaiting("waiting", 99))
        assertFalse(records.isWaiting("waiting", 100))
        assertFalse(records.isWaiting("resuming", 70))
        assertFalse(records.isWaiting("future", 70))
        assertFalse(records.isWaiting("ordinary", 70))
    }

    @Test
    fun corruptOrOverlongRecordsCannotBlockOrdinaryRecovery() {
        assertFalse(ArchivedRoutineApprovals.decode(null).isWaiting("old", 1))
        assertFalse(ArchivedRoutineApprovals.decode("{garbage").isWaiting("old", 1))
        val records = ArchivedRoutineApprovals.decode(
            """[{"ledgerId":"old","parkedAtMs":0,"expiresAtMs":999999999}]""",
        )
        assertTrue(records.isWaiting("old", 86_399_999))
        assertFalse(records.isWaiting("old", 86_400_000))
    }
}
