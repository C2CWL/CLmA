package com.clma.app.automation

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalGenerationTimeoutTest {
    @Test
    fun `timeout waits for the generation stop before returning`() = runTest {
        val job = Job()
        val events = mutableListOf<String>()
        val failure = awaitExternalGeneration(MutableStateFlow(job), timeoutMs = 10, stop = {
            events.add("stopping")
            delay(5)
            job.cancel()
            job.join()
            events.add("stopped")
        }, generationError = { error("timed-out runs must not be read as completed") })
        events.add("reported")
        assertEquals("exceeded 15-minute generation cap", failure)
        assertEquals(listOf("stopping", "stopped", "reported"), events)
    }

    @Test
    fun `natural completion does not cancel and is not always a success`() = runTest {
        val flow = MutableStateFlow<Job?>(null)
        assertNull(awaitExternalGeneration(flow, 10, { error("unexpected stop") }, { null }))
        assertEquals("generation failed", awaitExternalGeneration(flow, 10, { error("unexpected stop") }, { IllegalStateException() }))
    }
}
