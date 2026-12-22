package com.clma.app.data.ai

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class RetryReasonTest {
    @Test
    fun localizesClosedConnectionIncludingWrappedErrors() {
        assertEquals("连接已关闭", displayRetryReason(IOException("connection closed")) { "连接已关闭" })
        val wrapped = IOException(null, IOException(" Connection  Closed "))
        assertEquals("连接已关闭", displayRetryReason(wrapped) { "连接已关闭" })
    }

    @Test
    fun preservesDetailedProviderMessage() {
        val detail = "connection closed after 30s"
        assertEquals(detail, displayRetryReason(IOException(detail)) { error("unexpected translation") })
    }
}
