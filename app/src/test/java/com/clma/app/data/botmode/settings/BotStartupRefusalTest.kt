package com.clma.app.data.botmode.settings

import com.clma.ai.util.HttpException
import com.clma.ai.util.HttpFailureMetadata
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BotStartupRefusalTest {
    @Test
    fun recognizesTypedProviderRefusalInCauseChain() {
        val refusal = IllegalStateException("Provider refused").apply {
            addSuppressed(HttpFailureMetadata(429, null, emptyList()))
        }
        assertTrue(IllegalStateException("Request failed", refusal).isBotStartupRefusal())
        assertTrue(HttpException("Model missing", 404).isBotStartupRefusal())
    }

    @Test
    fun onlyUsesImageRefusalStatusesForImageGeneration() {
        assertTrue(HttpException("Image request refused", 403).isBotStartupRefusal(image = true))
        assertFalse(HttpException("Chat request refused", 403).isBotStartupRefusal())
        assertFalse(HttpException("Image endpoint missing", 404).isBotStartupRefusal(image = true))
    }

    @Test
    fun neverSwitchesAfterProviderOutputOrOnAmbiguousFailure() {
        val acknowledged = HttpException("Quota exceeded", 429).apply {
            addSuppressed(HttpFailureMetadata(429, null, emptyList(), outputStarted = true))
        }
        assertFalse(acknowledged.isBotStartupRefusal())
        assertFalse(acknowledged.isBotStartupRefusal(image = true))
        assertFalse(HttpException("Server error", 503).isBotStartupRefusal())
        assertFalse(IOException("Connection interrupted").isBotStartupRefusal(image = true))
        assertFalse(IllegalStateException("HTTP 429").isBotStartupRefusal())
    }

    @Test
    fun cancellationIsNeverARefusal() {
        val cancellation = CancellationException("Cancelled").apply {
            addSuppressed(HttpFailureMetadata(429, null, emptyList()))
        }
        assertFalse(cancellation.isBotStartupRefusal())
        assertFalse(IllegalStateException("Wrapped cancellation", cancellation).isBotStartupRefusal())
    }
}
