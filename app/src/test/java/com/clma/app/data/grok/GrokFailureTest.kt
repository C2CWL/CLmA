package com.clma.app.data.grok

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class GrokFailureTest {
    @Test
    fun refresh401AndInvalidGrantAskForReauthentication() {
        assertEquals(GrokFailureKind.AUTHENTICATION, grokHttpFailure(GrokStage.TOKEN_REFRESH, 401).kind)
        assertEquals(GrokFailureKind.AUTHENTICATION, grokHttpFailure(GrokStage.TOKEN_REFRESH, 400, true).kind)
        assertEquals(GrokFailureKind.HTTP, grokHttpFailure(GrokStage.TOKEN_REFRESH, 400).kind)
    }

    @Test
    fun accessDenialIdentifiesTheStageWithoutCallingItAnExpiredLogin() {
        val models = grokHttpFailure(GrokStage.MODELS, 403)
        val inference = grokHttpFailure(GrokStage.INFERENCE, 403)
        assertEquals(GrokFailureKind.PERMISSION, models.kind)
        assertEquals(GrokFailureKind.PERMISSION, inference.kind)
        assertTrue(models.message.orEmpty().contains("model list"))
        assertTrue(inference.message.orEmpty().contains("generating a response"))
        assertFalse(inference.message.orEmpty().contains("signing in again"))
    }

    @Test
    fun mapsTimeoutsWithoutLeakingConnectionDetails() {
        val secret = "token-from-request"
        assertEquals(GrokFailureKind.TIMEOUT, grokTransportFailure(GrokStage.DEVICE_APPROVAL, SocketTimeoutException(secret)).kind)
        assertEquals(GrokFailureKind.TIMEOUT, grokTransportFailure(GrokStage.DEVICE_CODE, InterruptedIOException("timeout")).kind)
        assertEquals(GrokFailureKind.TIMEOUT, grokHttpFailure(GrokStage.MODELS, 504).kind)
        val network = grokTransportFailure(GrokStage.TOKEN_REFRESH, UnknownHostException(secret))
        assertEquals(GrokFailureKind.NETWORK, network.kind)
        assertFalse(network.message.orEmpty().contains(secret))
    }
}
