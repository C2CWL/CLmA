package com.clma.app.ui.components.ai

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReasoningPickerImeOpeningTest {
    @Test
    fun waitsForImeAndACompleteLayoutFrameBeforeOpening() = runTest {
        val ime = MutableStateFlow(true)
        val firstFrame = CompletableDeferred<Unit>()
        val secondFrame = CompletableDeferred<Unit>()
        var frames = 0
        val open = async {
            awaitReasoningComposerAfterIme(ime, { ime.value }) {
                if (++frames == 1) firstFrame.await() else secondFrame.await()
            }
        }

        runCurrent()
        assertFalse(open.isCompleted)
        ime.value = false
        runCurrent()
        assertFalse(open.isCompleted)
        firstFrame.complete(Unit)
        runCurrent()
        assertFalse(open.isCompleted)
        secondFrame.complete(Unit)

        assertTrue(open.await())
    }

    @Test
    fun reopeningImeDuringLayoutDoesNotShowThePopup() = runTest {
        val ime = MutableStateFlow(false)
        var frames = 0
        val open = async {
            awaitReasoningComposerAfterIme(ime, { ime.value }) {
                if (++frames == 2) ime.value = true
            }
        }
        runCurrent()
        assertFalse(open.isCompleted)
        ime.value = false
        assertTrue(open.await())
    }

    @Test
    fun failedImeDismissalDoesNotLeaveAnIndefinitelyPendingOpen() = runTest {
        val ime = MutableStateFlow(true)
        assertFalse(awaitReasoningComposerAfterIme(ime, { ime.value }, {}))
    }
}
