package com.clma.app.subagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubAgentDispatchProfileTest {

    @Test
    fun `each profile gives a distinct delegation instruction`() {
        val guidance = SubAgentDispatchProfile.entries.map(SubAgentDispatchProfileRules::dispatchGuidance)
        assertEquals(5, guidance.toSet().size)
        assertTrue(guidance[0].contains("never delegate on your own initiative"))
        assertTrue(guidance[1].contains("work inline by default"))
        assertTrue(guidance[2].contains("proactively delegate"))
        assertTrue(guidance[3].contains("prefer parallel delegation"))
        assertTrue(guidance[4].contains("dispatch them before"))
    }

    @Test
    fun `enabled profiles preserve safety and avoid pointless delegation`() {
        SubAgentDispatchProfile.entries.filter { it != SubAgentDispatchProfile.NEVER }.forEach {
            val guidance = SubAgentDispatchProfileRules.dispatchGuidance(it)
            assertTrue(guidance.contains("Trivial replies and inseparable tasks may stay inline"))
            assertTrue(guidance.contains("approval policy, and safety constraints"))
            assertTrue(guidance.contains("state the concrete blocker"))
        }
    }

    @Test
    fun `enabled profiles require non-overlapping work and evidence reuse`() {
        SubAgentDispatchProfile.entries.filter { it != SubAgentDispatchProfile.NEVER }.forEach {
            val guidance = SubAgentDispatchProfileRules.dispatchGuidance(it)
            assertTrue(guidance.contains("assign a non-overlapping scope"))
            assertTrue(guidance.contains("pass facts already gathered"))
            assertTrue(guidance.contains("do not repeat its searches or reads"))
            assertTrue(guidance.contains("Read and reuse its returned evidence"))
            assertTrue(guidance.contains("fetch the full run with subagent_get"))
            assertTrue(guidance.contains("named gap, conflicting evidence, changed state"))
            assertTrue(guidance.contains("required safety check"))
            assertTrue(guidance.contains("inspect the failure before taking over"))
        }
    }

    @Test
    fun `NEVER forbids proactive delegation but is not a capability kill switch`() {
        assertFalse(
            "NEVER must forbid proactive delegation",
            SubAgentDispatchProfileRules.allowsProactiveDispatch(SubAgentDispatchProfile.NEVER),
        )
        // The tools stay registered and the engine accepts a dispatch, so an explicit user
        // request ("派个子代理去查") can actually be honoured. All-zero caps used to make that
        // impossible: timeout clamped to 0s, max_trips clamped to 0, global cap of 0.
        val c = SubAgentDispatchProfileRules.caps(SubAgentDispatchProfile.NEVER)
        assertTrue("global cap must be usable", c.globalCap > 0)
        assertTrue("per-assistant cap must be usable", c.perAssistantCap > 0)
        assertTrue("slot wait must be usable", c.slotWaitMs > 0)
        assertTrue("max trips ceiling must be usable", c.maxTripsCeiling > 0)
        assertTrue("timeout ceiling must be usable", c.timeoutCeilingSec > 0)
    }

    @Test
    fun `NEVER guidance honours an explicit current-turn user request`() {
        val guidance = SubAgentDispatchProfileRules.dispatchGuidance(SubAgentDispatchProfile.NEVER)
        assertTrue(guidance.contains("user explicitly asks"))
        assertTrue(guidance.contains("CURRENT"))
        assertTrue(guidance.contains("do all work inline"))
        assertTrue(guidance.contains("standard approval flow"))
        // It must not contain the proactive-delegation boilerplate used by the other postures.
        assertFalse(guidance.contains("proactively delegate"))
        assertFalse(guidance.contains("Act on this selection"))
    }

    @Test
    fun `all non-NEVER profiles allow proactive dispatch`() {
        SubAgentDispatchProfile.entries.filter { it != SubAgentDispatchProfile.NEVER }.forEach {
            assertTrue(
                "$it should allow proactive dispatch",
                SubAgentDispatchProfileRules.allowsProactiveDispatch(it),
            )
        }
    }

    @Test
    fun `NEVER caps are conservative but usable`() {
        val c = SubAgentDispatchProfileRules.caps(SubAgentDispatchProfile.NEVER)
        val normal = SubAgentDispatchProfileRules.caps(SubAgentDispatchProfile.NORMAL)
        assertEquals(4, c.globalCap)
        assertEquals(4, c.perAssistantCap)
        assertEquals(30_000L, c.slotWaitMs)
        assertEquals(8, c.maxTripsCeiling)
        assertEquals(300, c.timeoutCeilingSec)
        assertEquals(DescriptionTone.NEVER, c.descriptionTone)
        assertTrue("NEVER must stay below NORMAL", c.globalCap < normal.globalCap)
        assertTrue("NEVER must stay below NORMAL", c.timeoutCeilingSec < normal.timeoutCeilingSec)
    }

    @Test
    fun `NEVER clamps are usable for an explicit dispatch`() {
        assertEquals(8, SubAgentDispatchProfileRules.clampMaxTrips(SubAgentDispatchProfile.NEVER, 100))
        assertEquals(300, SubAgentDispatchProfileRules.clampTimeout(SubAgentDispatchProfile.NEVER, 9999))
        // 0 = unlimited (inherited from the parent assistant) must survive the clamp.
        assertEquals(0, SubAgentDispatchProfileRules.clampMaxTrips(SubAgentDispatchProfile.NEVER, 0))
        assertEquals(120, SubAgentDispatchProfileRules.clampTimeout(SubAgentDispatchProfile.NEVER, 120))
    }

    @Test
    fun `NORMAL has increased per-assistant default`() {
        val c = SubAgentDispatchProfileRules.caps(SubAgentDispatchProfile.NORMAL)
        assertEquals(30, c.globalCap)
        assertEquals(8, c.perAssistantCap)
        assertEquals(30_000L, c.slotWaitMs)
        assertEquals(60, c.maxTripsCeiling)
        assertEquals(1800, c.timeoutCeilingSec)
    }

    @Test
    fun `UNLEASHED is the maximum`() {
        val c = SubAgentDispatchProfileRules.caps(SubAgentDispatchProfile.UNLEASHED)
        assertEquals(64, c.globalCap)
        assertEquals(16, c.perAssistantCap)
        assertEquals(120_000L, c.slotWaitMs)
        assertEquals(60, c.maxTripsCeiling)
        assertEquals(3600, c.timeoutCeilingSec)
    }

    @Test
    fun `ASSIST is conservative`() {
        val c = SubAgentDispatchProfileRules.caps(SubAgentDispatchProfile.ASSIST)
        assertEquals(4, c.globalCap)
        assertEquals(1, c.perAssistantCap)
        assertEquals(10_000L, c.slotWaitMs)
        assertEquals(8, c.maxTripsCeiling)
        assertEquals(300, c.timeoutCeilingSec)
    }

    @Test
    fun `caps are monotonically non-decreasing from ASSIST to UNLEASHED`() {
        val order = listOf(
            SubAgentDispatchProfile.ASSIST,
            SubAgentDispatchProfile.NORMAL,
            SubAgentDispatchProfile.BURST,
            SubAgentDispatchProfile.UNLEASHED,
        )
        for (i in 0 until order.size - 1) {
            val a = SubAgentDispatchProfileRules.caps(order[i])
            val b = SubAgentDispatchProfileRules.caps(order[i + 1])
            assertTrue("globalCap ${order[i]} < ${order[i + 1]}", a.globalCap <= b.globalCap)
            assertTrue("perAssistantCap ${order[i]} < ${order[i + 1]}", a.perAssistantCap <= b.perAssistantCap)
        }
    }

    @Test
    fun `effectivePerAssistantCap honours the NEVER ceiling`() {
        assertEquals(4, SubAgentDispatchProfileRules.effectivePerAssistantCap(SubAgentDispatchProfile.NEVER, 5))
        assertEquals(2, SubAgentDispatchProfileRules.effectivePerAssistantCap(SubAgentDispatchProfile.NEVER, 2))
    }

    @Test
    fun `effectivePerAssistantCap takes min of profile and assistant`() {
        // NORMAL cap=8, assistant=5 → 5
        assertEquals(5, SubAgentDispatchProfileRules.effectivePerAssistantCap(SubAgentDispatchProfile.NORMAL, 5))
        // NORMAL cap=8, assistant=2 → 2
        assertEquals(2, SubAgentDispatchProfileRules.effectivePerAssistantCap(SubAgentDispatchProfile.NORMAL, 2))
        // BURST cap=8, assistant=16 → 8
        assertEquals(8, SubAgentDispatchProfileRules.effectivePerAssistantCap(SubAgentDispatchProfile.BURST, 16))
    }

    @Test
    fun `clampMaxTrips respects ceiling`() {
        assertEquals(8, SubAgentDispatchProfileRules.clampMaxTrips(SubAgentDispatchProfile.ASSIST, 100))
        assertEquals(60, SubAgentDispatchProfileRules.clampMaxTrips(SubAgentDispatchProfile.NORMAL, 100))
        assertEquals(60, SubAgentDispatchProfileRules.clampMaxTrips(SubAgentDispatchProfile.UNLEASHED, 100))
        assertEquals(5, SubAgentDispatchProfileRules.clampMaxTrips(SubAgentDispatchProfile.NORMAL, 5))
        // 0 = unlimited (inherited from the parent assistant) and must survive the clamp, so
        // ConversationToolStepLimits.clear() applies and the global budget governs the run.
        assertEquals(0, SubAgentDispatchProfileRules.clampMaxTrips(SubAgentDispatchProfile.NORMAL, 0))
    }

    @Test
    fun `clampTimeout respects ceiling`() {
        assertEquals(300, SubAgentDispatchProfileRules.clampTimeout(SubAgentDispatchProfile.ASSIST, 9999))
        assertEquals(1800, SubAgentDispatchProfileRules.clampTimeout(SubAgentDispatchProfile.NORMAL, 9999))
        assertEquals(3600, SubAgentDispatchProfileRules.clampTimeout(SubAgentDispatchProfile.UNLEASHED, 9999))
        assertEquals(100, SubAgentDispatchProfileRules.clampTimeout(SubAgentDispatchProfile.NORMAL, 100))
    }
}
