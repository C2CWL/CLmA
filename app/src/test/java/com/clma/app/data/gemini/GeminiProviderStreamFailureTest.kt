package com.clma.app.data.gemini

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiProviderStreamFailureTest {
    @Test
    fun cancelledOrDeniedSignInDoesNotEchoCallbackParameters() {
        assertTrue(geminiCallbackFailure("access_denied").contains("cancelled or permission was denied"))
        val untrusted = "Bearer fake-token&code=fake-code"
        assertEquals("Google sign-in failed. Start sign-in again.", geminiCallbackFailure(untrusted))
    }

    @Test
    fun revokedRefreshAndMissingServicePermissionsProvideDifferentNextSteps() {
        assertTrue(geminiFailure(GeminiStage.REFRESH, 400, reauthorize = true).contains("Sign in to Google again"))
        assertTrue(geminiFailure(GeminiStage.ACCESS, 403).contains("Check access"))
        assertTrue(geminiFailure(GeminiStage.REFRESH, 503).contains("Try again later"))
    }

    @Test
    fun modelListAndStreamingFailuresAreDistinct() {
        assertTrue(geminiFailure(GeminiStage.MODELS, 403).startsWith("Gemini model list failed (HTTP 403)"))
        assertTrue(geminiFailure(GeminiStage.STREAM, 404).contains("select an available model"))
        assertTrue(geminiFailure(GeminiStage.STREAM, 429).contains("Quota or rate limit reached"))
    }

    @Test
    fun networkErrorNeverExposesTransportExceptionText() {
        val failure = runCatching {
            geminiWithNetworkStage(GeminiStage.MODELS) {
                throw IOException("https://host/path?code=secret")
            }
        }.exceptionOrNull()
        assertEquals(geminiFailure(GeminiStage.MODELS), failure?.message)
        assertFalse(failure?.message.orEmpty().contains("secret"))
    }
}
