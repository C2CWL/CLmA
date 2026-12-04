package com.clma.app.data.grok

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GrokVerificationUrlTest {
    private val manual = "https://auth.x.ai/activate"

    @Test
    fun recognizesTrustedPreFilledLink() {
        val complete = "https://accounts.x.ai/activate?user_code=example"
        assertEquals(complete, grokVerificationUrl(complete, manual))
    }

    @Test
    fun fallsBackToSeparatelyValidatedManualLink() {
        for (unusable in listOf(null, "", "not-a-url", "https://auth.x.ai.attacker.test/activate")) {
            assertEquals(manual, grokVerificationUrl(unusable, manual))
        }
    }

    @Test
    fun refusesUnsafeSchemesCredentialsAndPorts() {
        for (unsafe in listOf(
            "intent://auth.x.ai/activate",
            "http://auth.x.ai/activate",
            "https://auth.x.ai@attacker.test/activate",
            "https://attacker.test@auth.x.ai/activate",
            "https://auth.x.ai:8443/activate",
            "https://auth.x.ai.attacker.test/activate",
        )) {
            assertNull(unsafe, grokVerificationUrl(unsafe, null))
        }
    }
}
