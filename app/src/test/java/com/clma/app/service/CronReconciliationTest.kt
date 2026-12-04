package com.clma.app.service

import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.data.db.entity.ScheduledJobRunEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class CronReconciliationTest {
    private val zone = ZoneId.of("UTC")
    private val at = Instant.parse("2026-12-04T08:00:00Z").toEpochMilli()

    private fun timer(catchup: String = "fire_all") = ScheduledJobEntity(
        id = "job", name = "Reminder", assistantId = "assistant", scheduleType = "cron",
        cronExpression = "* * * * *", createdAtMs = at - 120_000L, nextRunAtMs = at, catchup = catchup,
    )

    @Test fun `recovery respects policy and freezes actual chronological slots`() {
        val now = at + 170_000L
        assertEquals(emptyList<Long>(), dueCronRecoverySlots(timer("skip"), now, zone))
        assertEquals(listOf(at), dueCronRecoverySlots(timer("fire_once"), now, zone))
        assertEquals(listOf(at, at + 60_000L, at + 120_000L), dueCronRecoverySlots(timer(), now, zone))
        assertEquals(20, dueCronRecoverySlots(timer(), at + 100_000_000L, zone).size)
    }

    @Test fun `invalid stale cursors and exhausted bounds never create new work`() {
        val now = at + 60_000L
        assertTrue(dueCronRecoverySlots(timer().copy(nextRunAtMs = at + 1L), now, zone).isEmpty())
        assertTrue(dueCronRecoverySlots(timer().copy(enabled = false), now, zone).isEmpty())
        assertTrue(dueCronRecoverySlots(timer().copy(lastRunAtMs = now, maxRuns = 2, runsSoFar = 2), now, zone).isEmpty())
        assertTrue(dueCronRecoverySlots(timer().copy(endAtUnixMs = now - 1L), now, zone).isEmpty())
        assertTrue(dueCronRecoverySlots(timer().copy(nextRunAtMs = null), now, zone).isEmpty())
    }

    @Test fun `a once timer can restore its original slot after losing a cursor`() {
        val once = timer().copy(scheduleType = "once", atUnixMs = at, nextRunAtMs = null)
        assertEquals(listOf(at), dueCronRecoverySlots(once, at + 60_000L, zone))
        assertTrue(dueCronRecoverySlots(once, at - 1L, zone).isEmpty())
        assertTrue(dueCronRecoverySlots(once.copy(lastRunAtMs = at), at + 60_000L, zone).isEmpty())
    }

    @Test fun `recovery doesn't accept edited, paused, future or Bot event work`() {
        val timer = timer()
        val rev = recoveryRevision(timer)
        assertTrue(acceptsCronRecovery(timer.copy(lastRunAtMs = at, runsSoFar = 1), false, at, rev, at))
        assertFalse(acceptsCronRecovery(timer.copy(prompt = "different input"), false, at, rev, at))
        assertFalse(acceptsCronRecovery(timer.copy(actionsJson = "different action"), false, at, rev, at))
        assertFalse(acceptsCronRecovery(timer.copy(catchup = "skip"), false, at, rev, at))
        assertFalse(acceptsCronRecovery(timer.copy(enabled = false), false, at, rev, at))
        assertFalse(acceptsCronRecovery(timer, false, at + 1L, rev, at))
        assertFalse(acceptsCronRecovery(timer, true, at, rev, at))
        assertFalse(timer.copy(scheduleType = "event").supportsCronReconciliation(false))
    }

    @Test fun `legacy fallback cannot start a superseded or future slot`() {
        val cursor = timer().copy(nextRunAtMs = at + 60_000L)
        assertNull(regularCronDeliverySlot(cursor, at, at + 120_000L))
        assertNull(regularCronDeliverySlot(cursor, null, at))
        assertEquals(at + 60_000L, regularCronDeliverySlot(cursor, null, at + 120_000L))
        assertNull(regularCronDeliverySlot(cursor.copy(nextRunAtMs = null), null, at + 120_000L))
    }

    @Test fun `claim age does not justify replay and approvals aren't settled`() {
        val unfinished = ScheduledJobRunEntity(
            id = "claim", jobId = "job", mode = "llm", scheduledAtMs = at, startedAtMs = at, outcome = "success",
        )
        assertFalse(recoveryCanSettle(unfinished, at + 1L))
        assertTrue(recoveryCanSettle(unfinished, at + CRON_RECOVERY_STALE_MS + 1L))
        assertTrue(recoveryCanSettle(unfinished.copy(finishedAtMs = at + 1L), at + 2L))
        assertFalse(recoveryCanSettle(unfinished.copy(outcome = "awaiting_approval"), at + Long.MAX_VALUE / 2))
        assertFalse(recoveryCanSettle(unfinished.copy(outcome = "waiting_quota"), at + Long.MAX_VALUE / 2))
    }
}
