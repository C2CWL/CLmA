package com.clma.app.utils

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatEntryAccessTest {
    @Test
    fun onlyVerifiedChatsOpen() = runTest {
        assertEquals(ChatEntryAccess.Allowed, checkChatEntryAccess { true })
        assertEquals(ChatEntryAccess.Unavailable, checkChatEntryAccess { false })
    }

    @Test
    fun stalledOrFailedLookupExposesRetryRatherThanAllowingAccess() = runTest {
        assertEquals(ChatEntryAccess.Retryable, checkChatEntryAccess(timeoutMs = 10) { awaitCancellation() })
        assertEquals(ChatEntryAccess.Retryable, checkChatEntryAccess { error("fixture storage error") })
    }
}
