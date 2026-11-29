package com.clma.app.data.botmode.connections

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.mail.Message
import javax.mail.Session
import javax.mail.internet.MimeMessage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class BotMailboxTest {
    private val session = Session.getInstance(Properties())

    @Test
    fun htmlOnlyMailUsesVisibleTextWithoutActiveContent() {
        val raw = """
            MIME-Version: 1.0
            Content-Type: text/html; charset=UTF-8

            <p>Hello <a href="https://example.invalid">world</a></p><p>Second<br>line</p>
            <img src="https://example.invalid/track" alt="tracking">
            <script>script text</script><style>style text</style><div hidden>hidden text</div>
        """.trimIndent()
        val mail = MimeMessage(session, raw.byteInputStream())
        val text = BotMailbox.readContent(mail).text
        assertEquals("Hello world\nSecond\nline", text.trim())
        assertFalse(text.contains("https:"))
    }

    @Test
    fun outgoingMimeKeepsAllRecipientsAndAttachmentBytes() {
        val bytes = byteArrayOf(0, 4, -1)
        val message = BotMailbox.compose(
            session, "from@example.com", "one@example.com, two@example.com",
            "Subject", "Body", listOf(OutgoingMailAttachment("报告.bin", bytes)),
        )
        val wire = ByteArrayOutputStream().apply { message.writeTo(this) }.toByteArray()
        val parsed = MimeMessage(session, wire.inputStream())
        assertEquals(listOf("one@example.com", "two@example.com"), parsed.getRecipients(Message.RecipientType.TO).map { it.toString() })
        val content = BotMailbox.readContent(parsed)
        assertEquals("Body", content.text.trim())
        assertEquals("报告.bin", content.attachments.single().name)
        val multipart = parsed.content as javax.mail.internet.MimeMultipart
        assertArrayEquals(bytes, multipart.getBodyPart(1).inputStream.use { it.readBytes() })
    }

    @Test
    fun attachmentCopyEnforcesDecodedByteLimit() {
        val bytes = byteArrayOf(1, 2, 3)
        val output = ByteArrayOutputStream()
        BotMailbox.copyAttachment(ByteArrayInputStream(bytes), output, bytes.size)
        assertArrayEquals(bytes, output.toByteArray())
        assertThrows(MailAttachmentLimit::class.java) {
            BotMailbox.copyAttachment(ByteArrayInputStream(bytes), ByteArrayOutputStream(), bytes.size - 1)
        }
    }

    @Test
    fun attachmentNamesCannotEscapeTheirDirectory() {
        assertEquals("_report.pdf", BotMailbox.safeName("../report.pdf", 0))
        assertEquals("attachment-2", BotMailbox.safeName("..", 1))
    }

    @Test
    fun olderPageBoundarySurvivesNewMailAndExpungedCursor() {
        val currentUids = (10L..350L step 10).filter { it != 130L && it != 20L } + 900L
        val sequence = BotMailbox.newestOlderSequence(currentUids.size, 130L) { currentUids[it - 1] }
        assertEquals(11, sequence)
        assertEquals(120L, currentUids[sequence - 1])
        assertEquals(0, BotMailbox.newestOlderSequence(currentUids.size, 10L) { currentUids[it - 1] })
    }

    @Test
    fun cursorRoundTripsFolderNamesWithColons() {
        val cursor = MailCursor(17, 80, "Archive:2026")
        assertEquals(cursor, MailCursor.parse(cursor.toString()))
    }
}
