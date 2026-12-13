package com.clma.app.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAuthenticationPolicyTest {
    @Test
    fun `only the built-in loopback authorities are accepted`() {
        assertTrue(allowsWebRequest(8080, "127.0.0.1:8080", null))
        assertTrue(allowsWebRequest(8080, "localhost:8080", "http://localhost:8080"))
        assertFalse(allowsWebRequest(8080, "example.org:8080", null))
        assertFalse(allowsWebRequest(8080, "localhost:8081", null))
        assertFalse(allowsWebRequest(8080, null, null))
    }

    @Test
    fun `different and opaque origins cannot call the API`() {
        assertFalse(allowsWebRequest(8080, "localhost:8080", "http://localhost:8081"))
        assertFalse(allowsWebRequest(8080, "localhost:8080", "null"))
    }
}
