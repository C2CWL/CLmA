package com.clma.app.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAuthenticationPolicyTest {
    @Test
    fun lanAlwaysRequiresAuthentication() {
        assertTrue(requiresWebAuthentication(localhostOnly = false, localAuthenticationEnabled = false))
        assertTrue(requiresWebAuthentication(localhostOnly = false, localAuthenticationEnabled = true))
    }

    @Test
    fun loopbackRetainsTheUsersPreference() {
        assertFalse(requiresWebAuthentication(localhostOnly = true, localAuthenticationEnabled = false))
        assertTrue(requiresWebAuthentication(localhostOnly = true, localAuthenticationEnabled = true))
    }
}
