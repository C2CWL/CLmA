package com.clma.app.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualDisplayNotificationsTest {
    @Test
    fun `running display notification remains until the last display closes`() {
        assertTrue(shouldShowDisplayNotification(4))
        assertTrue(shouldShowDisplayNotification(1))
        assertFalse(shouldShowDisplayNotification(0))
    }
}
