package com.clma.app.data.ai

import com.clma.app.R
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
        val shown = displayRetryReason(IOException(detail)) {
            if (it == R.string.ui_raw_error) "%1\$s：%2\$s" else "连接已关闭"
        }
        assertEquals("连接已关闭：$detail", shown)
    }
}
