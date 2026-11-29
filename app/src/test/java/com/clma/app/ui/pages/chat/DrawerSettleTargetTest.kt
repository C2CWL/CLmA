package com.clma.app.ui.pages.chat

import androidx.compose.material3.DrawerValue
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerSettleTargetTest {
    private fun settle(offset: Float, velocity: Float) = drawerSettleTarget(
        offset, velocity, closedAnchor = -320f, openAnchor = 0f, velocityThreshold = 125f,
    )

    @Test
    fun fastSwipeClosesBeforeHalfway() {
        assertEquals(DrawerValue.Closed, settle(offset = -40f, velocity = -125f))
    }

    @Test
    fun fastSwipeOpensBeforeHalfway() {
        assertEquals(DrawerValue.Open, settle(offset = -280f, velocity = 125f))
    }

    @Test
    fun slowReleaseBeforeHalfwayReturnsToOrigin() {
        assertEquals(DrawerValue.Open, settle(offset = -40f, velocity = -1f))
        assertEquals(DrawerValue.Closed, settle(offset = -280f, velocity = 1f))
    }

    @Test
    fun slowReleasePastHalfwayGoesToOtherAnchor() {
        assertEquals(DrawerValue.Closed, settle(offset = -180f, velocity = 0f))
        assertEquals(DrawerValue.Open, settle(offset = -140f, velocity = 0f))
    }

    @Test
    fun reversingDirectionBeforeReleaseOverridesDisplacement() {
        assertEquals(DrawerValue.Open, settle(offset = -220f, velocity = 200f))
        assertEquals(DrawerValue.Closed, settle(offset = -100f, velocity = -200f))
    }

    @Test
    fun mirroredPanelFollowsPhysicalSwipeDirection() {
        val closed = 320f
        val open = 0f
        assertEquals(DrawerValue.Closed, drawerSettleTarget(40f, 200f, closed, open, 125f))
        assertEquals(DrawerValue.Open, drawerSettleTarget(280f, -200f, closed, open, 125f))
    }
}
