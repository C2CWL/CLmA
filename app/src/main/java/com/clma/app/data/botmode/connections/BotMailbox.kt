// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/routes/email.ts, server/email/service.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.connections

import java.util.Properties
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.FetchProfile
import javax.mail.Part
import javax.mail.Session
import javax.mail.UIDFolder
import javax.mail.internet.ContentType
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.internet.MimeUtility
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class MailEntry(
    val uid: Long,
    val subject: String,
    val from: String,
    val date: String,
    val unread: Boolean = false,
    val flagged: Boolean = false,
)
internal data class MailPage(val validity: Long, val entries: List<MailEntry>)

internal object BotMailbox {
    suspend fun inbox(account: BotMailAccount, includeFlags: Boolean = false): MailPage =
        withInbox(account) { folder, uids ->
            val count = folder.messageCount
            val messages = if (count == 0) emptyArray() else folder.getMessages((count - 19).coerceAtLeast(1), count)
            if (messages.isEmpty()) return@withInbox MailPage(uids.uidValidity, emptyList())
            folder.fetch(messages, FetchProfile().apply {
                add(FetchProfile.Item.ENVELOPE)
                add(UIDFolder.FetchProfileItem.UID)
                if (includeFlags) add(FetchProfile.Item.FLAGS)
            })
            MailPage(uids.uidValidity, messages.reversed().map {
                MailEntry(
                    uids.getUID(it),
                    it.subject.orEmpty().take(300),
                    it.from.orEmpty().joinToString().take(500),
                    it.sentDate?.toInstant()?.toString().orEmpty(),
                    unread = includeFlags && !it.isSet(Flags.Flag.SEEN),
                    flagged = includeFlags && it.isSet(Flags.Flag.FLAGGED),
                )
            })
        }

    suspend fun read(account: BotMailAccount, validity: Long, uid: Long): String =
        withInbox(account) { _, uids ->
            require(validity == uids.uidValidity)
            plainText(requireNotNull(uids.getMessageByUID(uid)), 0).orEmpty()
        }

    suspend fun send(account: BotMailAccount, to: String, subject: String, body: String) = withContext(Dispatchers.IO) {
        require(to.length <= 254 && to.none { it.isISOControl() })
        require(subject.length <= 300 && subject.none { it.isISOControl() })
        require(body.length in 1..20_000)
        val recipient = address(to)
        val protocol = if (account.smtpStartTls) "smtp" else "smtps"
        val session = session(protocol, account.smtpStartTls)
        val message = MimeMessage(session).apply {
            setFrom(address(account.address))
            addRecipient(javax.mail.Message.RecipientType.TO, recipient)
            setSubject(subject, "UTF-8")
            setText(body, "UTF-8")
            saveChanges()
        }
        val transport = session.getTransport(protocol)
        try {
            transport.connect(account.smtpHost, account.smtpPort, account.username, account.password)
            transport.sendMessage(message, arrayOf(recipient))
        } finally {
            runCatching { transport.close() }
        }
    }

    private fun address(raw: String): InternetAddress = InternetAddress(raw, true).apply {
        validate()
        require(!isGroup && address == raw && '@' in raw)
    }

    private suspend fun <T> withInbox(account: BotMailAccount, read: (Folder, UIDFolder) -> T): T =
        withContext(Dispatchers.IO) {
            val protocol = if (account.imapStartTls) "imap" else "imaps"
            val store = session(protocol, account.imapStartTls).getStore(protocol)
            try {
                store.connect(account.imapHost, account.imapPort, account.username, account.password)
                val folder = store.getFolder("INBOX")
                folder.open(Folder.READ_ONLY)
                try {
                    read(folder, folder as UIDFolder)
                } finally {
                    runCatching { folder.close(false) }
                }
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

    private fun plainText(part: Part, depth: Int): String? {
        if (depth > 5 || part.disposition.equals(Part.ATTACHMENT, ignoreCase = true) || part.fileName != null) return null
        if (part.isMimeType("text/plain")) {
            val charset = runCatching {
                val mime = ContentType(part.contentType).getParameter("charset") ?: "US-ASCII"
                charset(MimeUtility.javaCharset(mime))
            }.getOrDefault(Charsets.UTF_8)
            return part.inputStream.reader(charset).use { reader ->
                val chars = CharArray(12_000)
                var size = 0
                while (size < chars.size) {
                    val read = reader.read(chars, size, chars.size - size)
                    if (read <= 0) break
                    size += read
                }
                String(chars, 0, size)
            }
        }
        if (!part.isMimeType("multipart/*")) return null
        val multipart = part.content as? MimeMultipart ?: return null
        for (index in 0 until multipart.count.coerceAtMost(30)) {
            plainText(multipart.getBodyPart(index), depth + 1)?.let { return it }
        }
        return null
    }
}
