// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/routes/email.ts, server/email/service.ts, server/email/client.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.connections

import com.sun.mail.imap.IMAPFolder
import java.io.InputStream
import java.io.OutputStream
import java.util.Properties
import javax.activation.DataHandler
import javax.mail.FetchProfile
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Part
import javax.mail.Session
import javax.mail.UIDFolder
import javax.mail.internet.ContentType
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.internet.MimeUtility
import javax.mail.util.ByteArrayDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist

internal data class MailEntry(
    val uid: Long,
    val subject: String,
    val from: String,
    val date: String,
    val unread: Boolean = false,
    val flagged: Boolean = false,
)
internal data class MailCursor(val validity: Long, val beforeUid: Long, val folder: String) {
    override fun toString() = "$validity:$beforeUid:$folder"

    companion object {
        fun parse(value: String): MailCursor {
            val parts = value.split(':', limit = 3)
            require(parts.size == 3)
            return MailCursor(parts[0].toLong(), parts[1].toLong(), parts[2])
        }
    }
}

internal data class MailPage(val validity: Long, val entries: List<MailEntry>, val next: MailCursor?)
internal data class MailFolder(val name: String, val sent: Boolean = false)
internal data class MailAttachment(val name: String, val size: Int)
internal data class MailContent(val text: String, val attachments: List<MailAttachment>)
internal data class OutgoingMailAttachment(val name: String, val bytes: ByteArray)
internal class MailAttachmentLimit : IllegalArgumentException()

internal object BotMailbox {
    const val INBOX = "INBOX"
    const val ATTACHMENT_BYTES = 10 * 1024 * 1024
    const val OUTGOING_ATTACHMENTS = 5
    private const val PAGE_SIZE = 20

    suspend fun folders(account: BotMailAccount): List<MailFolder> = withStore(account) { store ->
        val folders = store.defaultFolder.list("*").mapNotNull { folder ->
            if (folder.fullName.equals(INBOX, ignoreCase = true) || folder.type and Folder.HOLDS_MESSAGES == 0) {
                return@mapNotNull null
            }
            val sent = (folder as? IMAPFolder)?.attributes.orEmpty().any { it.equals("\\Sent", ignoreCase = true) }
            MailFolder(folder.fullName, sent)
        }
        listOf(MailFolder(INBOX)) + folders.sortedWith(compareByDescending<MailFolder> { it.sent }.thenBy { it.name })
    }

    suspend fun inbox(account: BotMailAccount, includeFlags: Boolean = false): MailPage =
        page(account, INBOX, includeFlags = includeFlags)

    suspend fun page(
        account: BotMailAccount,
        name: String,
        cursor: MailCursor? = null,
        includeFlags: Boolean = false,
    ): MailPage =
        withFolder(account, name) { folder, uids ->
            val validity = uids.uidValidity
            val count = folder.messageCount
            val end = if (cursor == null) count else {
                require(cursor.validity == validity && cursor.beforeUid > 0 && cursor.folder == name)
                newestOlderSequence(count, cursor.beforeUid) { uids.getUID(folder.getMessage(it)) }
            }
            if (end == 0) return@withFolder MailPage(validity, emptyList(), null)
            val first = (end - PAGE_SIZE + 1).coerceAtLeast(1)
            val messages = folder.getMessages(first, end)
            folder.fetch(messages, FetchProfile().apply {
                add(FetchProfile.Item.ENVELOPE)
                add(UIDFolder.FetchProfileItem.UID)
                if (includeFlags) add(FetchProfile.Item.FLAGS)
            })
            val entries = messages.reversed().mapNotNull {
                val uid = uids.getUID(it)
                check(uid > 0)
                if (cursor != null && uid >= cursor.beforeUid) return@mapNotNull null
                MailEntry(
                    uid, it.subject.orEmpty().take(300), it.from.orEmpty().joinToString().take(500),
                    it.sentDate?.toInstant()?.toString().orEmpty(),
                    unread = includeFlags && !it.isSet(Flags.Flag.SEEN),
                    flagged = includeFlags && it.isSet(Flags.Flag.FLAGGED),
                )
            }
            check(entries.isNotEmpty())
            MailPage(validity, entries, if (first > 1) MailCursor(validity, entries.last().uid, name) else null)
        }

    // IMAP sequence numbers can move between requests. Find the boundary by UID.
    internal fun newestOlderSequence(count: Int, beforeUid: Long, uidAt: (Int) -> Long): Int {
        var low = 1
        var high = count
        while (low <= high) {
            val middle = low + (high - low) / 2
            val uid = uidAt(middle)
            check(uid > 0)
            if (uid < beforeUid) low = middle + 1 else high = middle - 1
        }
        return high
    }

    suspend fun read(account: BotMailAccount, validity: Long, uid: Long, folder: String = INBOX): MailContent =
        withMessage(account, folder, validity, uid, ::readContent)

    internal fun readContent(message: Message): MailContent {
        val parts = mailParts(message)
        val plain = parts.plain?.let(::readText).orEmpty()
        val text = plain.ifBlank {
            parts.html?.let { html ->
                val document = Jsoup.parse(readText(html))
                document.select("script,style,template,iframe,object,svg,head,[hidden]").remove()
                Cleaner(Safelist.none().addTags("br", "p", "div", "li", "tr", "blockquote", "pre"))
                    .clean(document).body().apply {
                        select("p,div,li,tr,blockquote,pre").forEach { it.appendText("\n") }
                    }.wholeText().trim().take(12_000)
            }.orEmpty()
        }
        return MailContent(text, parts.attachments.mapIndexed { index, part ->
            val name = part.fileName?.let { raw -> runCatching { MimeUtility.decodeText(raw) }.getOrDefault(raw) }
            MailAttachment(safeName(name, index), part.size)
        })
    }

    suspend fun download(
        account: BotMailAccount,
        folder: String,
        validity: Long,
        uid: Long,
        index: Int,
        output: OutputStream,
    ) = withMessage(account, folder, validity, uid) { message ->
        val part = requireNotNull(mailParts(message).attachments.getOrNull(index))
        part.inputStream.use { copyAttachment(it, output, ATTACHMENT_BYTES) }
    }

    suspend fun send(
        account: BotMailAccount,
        to: String,
        subject: String,
        body: String,
        attachments: List<OutgoingMailAttachment> = emptyList(),
    ) = withContext(Dispatchers.IO) {
        val protocol = if (account.smtpStartTls) "smtp" else "smtps"
        val session = session(protocol, account.smtpStartTls)
        val message = compose(session, account.address, to, subject, body, attachments)
        val transport = session.getTransport(protocol)
        try {
            transport.connect(account.smtpHost, account.smtpPort, account.username, account.password)
            transport.sendMessage(message, message.allRecipients)
        } finally {
            runCatching { transport.close() }
        }
    }

    internal fun compose(
        session: Session,
        from: String,
        to: String,
        subject: String,
        body: String,
        attachments: List<OutgoingMailAttachment>,
    ): MimeMessage {
        require(to.length <= 5_100 && to.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() })
        val addresses = to.split(',', limit = 21)
        require(addresses.size <= 20)
        val recipients = addresses.map { address(it.trim()) }.toTypedArray()
        require(subject.length <= 300 && subject.none { it.isISOControl() })
        require(body.length in 1..20_000)
        require(attachments.size <= OUTGOING_ATTACHMENTS && attachments.sumOf { it.bytes.size.toLong() } <= ATTACHMENT_BYTES)
        return MimeMessage(session).apply {
            setFrom(address(from))
            setRecipients(Message.RecipientType.TO, recipients)
            setSubject(subject, "UTF-8")
            if (attachments.isEmpty()) {
                setText(body, "UTF-8")
            } else {
                setContent(MimeMultipart().apply {
                    addBodyPart(MimeBodyPart().apply { setText(body, "UTF-8") })
                    for (file in attachments) {
                        addBodyPart(MimeBodyPart().apply {
                            dataHandler = DataHandler(ByteArrayDataSource(file.bytes, "application/octet-stream"))
                            fileName = MimeUtility.encodeText(file.name, "UTF-8", null)
                            disposition = Part.ATTACHMENT
                        })
                    }
                })
            }
            saveChanges()
        }
    }

    private fun address(raw: String): InternetAddress = InternetAddress(raw, true).apply {
        validate()
        require(raw.length <= 254 && !isGroup && address == raw && '@' in raw)
    }

    private suspend fun <T> withMessage(
        account: BotMailAccount, name: String, validity: Long, uid: Long, read: (Message) -> T,
    ): T = withFolder(account, name) { _, uids ->
        require(validity == uids.uidValidity && uid > 0)
        read(requireNotNull(uids.getMessageByUID(uid)))
    }

    private suspend fun <T> withFolder(
        account: BotMailAccount, name: String, read: (Folder, UIDFolder) -> T,
    ): T = withStore(account) { store ->
        require(name.length in 1..1024 && name.none { it.isISOControl() })
        val folder = store.getFolder(name)
        folder.open(Folder.READ_ONLY)
        try {
            read(folder, folder as UIDFolder)
        } finally {
            runCatching { folder.close(false) }
        }
    }

    private suspend fun <T> withStore(account: BotMailAccount, read: (javax.mail.Store) -> T): T =
        withContext(Dispatchers.IO) {
            val protocol = if (account.imapStartTls) "imap" else "imaps"
            val store = session(protocol, account.imapStartTls).getStore(protocol)
            try {
                store.connect(account.imapHost, account.imapPort, account.username, account.password)
                read(store)
            } finally {
                runCatching { store.close() }
            }
        }

    private fun session(protocol: String, startTls: Boolean): Session = Session.getInstance(Properties().apply {
        put("mail.$protocol.ssl.checkserveridentity", "true")
        put("mail.$protocol.starttls.enable", startTls.toString())
        put("mail.$protocol.starttls.required", startTls.toString())
        put("mail.$protocol.connectiontimeout", "10000")
        put("mail.$protocol.timeout", "15000")
        put("mail.$protocol.writetimeout", "15000")
        put("mail.$protocol.auth", "true")
        put("mail.$protocol.peek", "true")
        put("mail.mime.address.strict", "true")
    })

    private class MailParts {
        var plain: Part? = null
        var html: Part? = null
        val attachments = mutableListOf<Part>()
    }

    private fun mailParts(message: Message): MailParts = MailParts().apply {
        var remaining = 100
        fun visit(part: Part, depth: Int) {
            if (depth > 8 || remaining-- <= 0) return
            when {
                part.disposition.equals(Part.ATTACHMENT, ignoreCase = true) || part.fileName != null ->
                    attachments.add(part)
                part.isMimeType("text/plain") -> if (plain == null) plain = part
                part.isMimeType("text/html") -> if (html == null) html = part
                part.isMimeType("multipart/*") -> {
                    val multipart = part.content as? MimeMultipart ?: return
                    for (index in 0 until multipart.count) {
                        if (remaining <= 0) break
                        visit(multipart.getBodyPart(index), depth + 1)
                    }
                }
                else -> attachments.add(part)
            }
        }
        visit(message, 0)
    }

    private fun readText(part: Part): String {
        val charset = runCatching {
            val mime = ContentType(part.contentType).getParameter("charset") ?: "US-ASCII"
            charset(MimeUtility.javaCharset(mime))
        }.getOrDefault(Charsets.UTF_8)
        val chars = CharArray(if (part.isMimeType("text/html")) 128_000 else 12_000)
        return part.inputStream.reader(charset).use { reader ->
            var size = 0
            while (size < chars.size) {
                val read = reader.read(chars, size, chars.size - size)
                if (read <= 0) break
                size += read
            }
            String(chars, 0, size)
        }
    }

    fun safeName(raw: String?, index: Int): String =
        raw.orEmpty().map { char ->
            if (char.isISOControl() || Character.getType(char) == Character.FORMAT.toInt() ||
                char in "/\\:<>|?*\"" || char.isSurrogate()
            ) '_' else char
        }.joinToString("").trim().trimStart('.').take(75).trimEnd('.', ' ')
            .ifBlank { "attachment-${index + 1}" }

    fun copyAttachment(input: InputStream, output: OutputStream, limit: Int) {
        val buffer = ByteArray(8192)
        var remaining = limit
        while (true) {
            val size = input.read(buffer, 0, minOf(buffer.size, remaining + 1))
            if (size < 0) return
            if (size > remaining) throw MailAttachmentLimit()
            output.write(buffer, 0, size)
            remaining -= size
        }
    }
}
