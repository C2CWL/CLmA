package com.clma.app.data.botmode.connections

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class StagedMailFile(val id: String, val name: String, val bytes: Long) {
    val reference: String get() = "$id/$name"
}

/** Only documents selected by the user are available to the send tool. */
internal class BotMailFiles(private val context: Context, botId: String, accountId: String) {
    private val root = File(context.cacheDir, "mail-drafts/${UUID.fromString(botId)}/${UUID.fromString(accountId)}")

    suspend fun list(): List<StagedMailFile> = withContext(Dispatchers.IO) {
        lock.withLock { entries() }
    }

    suspend fun stage(uri: Uri) = withContext(Dispatchers.IO) {
        lock.withLock {
            val entries = entries()
            val remaining = BotMailbox.ATTACHMENT_BYTES - entries.sumOf { it.bytes }
            if (entries.size >= BotMailbox.OUTGOING_ATTACHMENTS || remaining <= 0) throw MailAttachmentLimit()
            val resolver = context.contentResolver
            val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            val name = BotMailbox.safeName(displayName, entries.size)
            val directory = File(root, UUID.randomUUID().toString())
            check(directory.mkdirs())
            try {
                requireNotNull(resolver.openInputStream(uri)).use { input ->
                    File(directory, ".partial").outputStream().use { output ->
                        BotMailbox.copyAttachment(input, output, remaining.toInt())
                    }
                }
                check(File(directory, ".partial").renameTo(File(directory, name)))
            } catch (e: Exception) {
                directory.deleteRecursively()
                throw e
            }
        }
    }

    suspend fun remove(reference: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            entries().firstOrNull { it.reference == reference }?.let {
                check(File(root, it.id).deleteRecursively())
            }
        }
    }

    suspend fun resolve(references: List<String>): List<OutgoingMailAttachment> = withContext(Dispatchers.IO) {
        if (references.isEmpty()) return@withContext emptyList()
        require(references.size <= BotMailbox.OUTGOING_ATTACHMENTS && references.distinct() == references)
        lock.withLock {
            val entries = entries().associateBy { it.reference }
            var remaining = BotMailbox.ATTACHMENT_BYTES
            references.map { reference ->
                val entry = entries[reference] ?: throw ConnectionFailure("mail_attachment_unavailable")
                if (entry.bytes > remaining) throw MailAttachmentLimit()
                val bytes = ByteArrayOutputStream(entry.bytes.toInt()).use { output ->
                    File(File(root, entry.id), entry.name).inputStream().use {
                        BotMailbox.copyAttachment(it, output, remaining)
                    }
                    output.toByteArray()
                }
                remaining -= bytes.size
                OutgoingMailAttachment(entry.name, bytes)
            }
        }
    }

    private fun entries(): List<StagedMailFile> = root.listFiles().orEmpty().mapNotNull { directory ->
        // A process may be killed while copying. Ignore incomplete copies.
        val file = directory.listFiles()?.singleOrNull()?.takeIf { it.isFile && !it.name.startsWith('.') }
            ?: return@mapNotNull null
        StagedMailFile(directory.name, file.name, file.length())
    }.sortedBy { it.name }

    private companion object {
        val lock = Mutex()
    }
}
