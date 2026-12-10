package com.clma.app.data.ai

import com.clma.ai.util.HttpException
import com.clma.ai.util.HttpFailureMetadata
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelStartupRefusalTest {
    @Test
    fun recognizesTypedProviderRefusalInCauseChain() {
        val refusal = IllegalStateException("Provider refused").apply {
            addSuppressed(HttpFailureMetadata(429, null, emptyList()))
        }
        assertTrue(IllegalStateException("Request failed", refusal).isModelStartupRefusal())
        assertTrue(HttpException("Model missing", 404).isModelStartupRefusal())
    }

    @Test
    fun onlyUsesImageRefusalStatusesForImageGeneration() {
        assertTrue(HttpException("Image request refused", 403).isModelStartupRefusal(image = true))
        assertFalse(HttpException("Chat request refused", 403).isModelStartupRefusal())
        assertFalse(HttpException("Image endpoint missing", 404).isModelStartupRefusal(image = true))
    }

    @Test
    fun neverSwitchesAfterProviderOutputOrOnAmbiguousFailure() {
        val acknowledged = HttpException("Quota exceeded", 429).apply {
            addSuppressed(HttpFailureMetadata(429, null, emptyList(), outputStarted = true))
        }
        assertFalse(acknowledged.isModelStartupRefusal())
        assertFalse(acknowledged.isModelStartupRefusal(image = true))
        assertFalse(HttpException("Server error", 503).isModelStartupRefusal())
        assertFalse(IOException("Connection interrupted").isModelStartupRefusal(image = true))
        assertFalse(IllegalStateException("HTTP 429").isModelStartupRefusal())
    }

    @Test
    fun cancellationIsNeverARefusal() {
        val cancellation = CancellationException("Cancelled").apply {
            addSuppressed(HttpFailureMetadata(429, null, emptyList()))
        }
        assertFalse(cancellation.isModelStartupRefusal())
        assertFalse(IllegalStateException("Wrapped cancellation", cancellation).isModelStartupRefusal())
    }
}
