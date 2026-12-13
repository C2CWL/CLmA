package com.clma.app.web

import com.clma.ai.ui.UIMessagePart
import com.clma.app.utils.JsonInstant
import com.clma.app.web.dto.SendMessageRequest
import com.clma.app.web.dto.WebInputPart
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WebMessageInputTest {
    @Test
    fun `request has no raw document or tool part variants`() {
        listOf("document", "tool").forEach { type ->
            assertThrows(SerializationException::class.java) {
                JsonInstant.decodeFromString<SendMessageRequest>("""{"parts":[{"type":"$type"}]}""")
            }
        }
    }

    @Test
    fun `send resolves uploads via the server and edit reuses only the original attachment`() = runTest {
        val attachment = UIMessagePart.Document("file:///upload/example.txt", "example.txt")
        val parts = resolveWebInputParts(listOf(WebInputPart.Upload(17)), resolveUpload = { id ->
            assertEquals(17L, id)
            attachment
        })
        assertEquals(listOf(attachment), parts)
        assertEquals(listOf(attachment), resolveWebInputParts(
            listOf(WebInputPart.RetainedAttachment(1)),
            resolveUpload = { error("unexpected lookup") },
            originalParts = listOf(UIMessagePart.Text("old"), attachment),
        ))
    }

    @Test(expected = BadRequestException::class)
    fun `send cannot retain an attachment by index`() = runTest {
        resolveWebInputParts(listOf(WebInputPart.RetainedAttachment(0)), resolveUpload = { error("unexpected lookup") })
        Unit
    }
}
