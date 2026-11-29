// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/EmailMailbox.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.clma.app.R
import com.clma.app.data.botmode.connections.*
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotInboxDialog(botId: String, close: () -> Unit) = key(botId) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context, botId) { BotConnectionStore(context, botId) }
    var account by remember { mutableStateOf<BotMailAccount?>(null) }
    var folders by remember { mutableStateOf(listOf(MailFolder(BotMailbox.INBOX))) }
    var folder by remember { mutableStateOf(MailFolder(BotMailbox.INBOX)) }
    var menuOpen by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<MailPage?>(null) }
    var entries by remember { mutableStateOf(emptyList<MailEntry>()) }
    var selected by remember { mutableStateOf<MailEntry?>(null) }
    var body by remember { mutableStateOf<MailContent?>(null) }
    var staged by remember { mutableStateOf(emptyList<StagedMailFile>()) }
    var showStaged by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    suspend fun operate(action: suspend () -> Unit) {
        busy = true
        error = null
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (_: MailAttachmentLimit) {
            error = R.string.bot_mail_limit
        } catch (_: Exception) {
            error = R.string.bot_connections_failed
        } finally {
            busy = false
        }
    }

    fun run(action: suspend () -> Unit) {
        if (!busy) scope.launch { operate(action) }
    }

    suspend fun currentAccount(): BotMailAccount {
        val current = withContext(Dispatchers.IO) { store.mail() }
        return requireNotNull(current?.takeIf { it.id == account?.id })
    }

    fun files(current: BotMailAccount) = BotMailFiles(context, botId, current.id)

    suspend fun load(target: MailFolder, older: Boolean = false) {
        val current = currentAccount()
        val cursor = if (older) requireNotNull(page?.next) else null
        val result = BotMailbox.page(current, target.name, cursor)
        page = result
        entries = if (older) entries + result.entries else result.entries
        folder = target
    }

    suspend fun refresh() {
        val current = withContext(Dispatchers.IO) { store.mail() }
        if (current?.id != account?.id) {
            folder = MailFolder(BotMailbox.INBOX)
            folders = listOf(folder)
            page = null
            entries = emptyList()
            staged = emptyList()
            showStaged = false
        }
        account = current
        if (current != null) {
            staged = files(current).list()
            load(folder.takeIf { page != null } ?: MailFolder(BotMailbox.INBOX))
            folders = BotMailbox.folders(current)
        }
    }

    LaunchedEffect(store) { operate { refresh() } }

    val pickAttachment = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run {
            val mailFiles = files(currentAccount())
            mailFiles.stage(uri)
            staged = mailFiles.list()
        }
    }
    val saveAttachment = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val file = pendingSave
        pendingSave = null
        if (file != null) run {
            withContext(Dispatchers.IO) {
                try {
                    if (uri != null) {
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
                            file.inputStream().use { it.copyTo(output) }
                        }
                    }
                } finally {
                    file.parentFile?.deleteRecursively()
                }
            }
        }
    }

    fun download(index: Int, attachment: MailAttachment, save: Boolean) = run {
        val current = currentAccount()
        val validity = requireNotNull(page).validity
        val uid = requireNotNull(selected).uid
        val name = folder.name
        val file = withContext(Dispatchers.IO) {
            val root = File(context.cacheDir, "mail-previews").apply { mkdirs() }
            val expiry = System.currentTimeMillis() - 24 * 60 * 60 * 1000
            root.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEachIndexed { index, cached ->
                if (index >= 9 || cached.lastModified() < expiry) cached.deleteRecursively()
            }
            val directory = java.nio.file.Files.createTempDirectory(root.toPath(), "mail-").toFile()
            try {
                File(directory, attachment.name).apply {
                    outputStream().use { BotMailbox.download(current, name, validity, uid, index, it) }
                }
            } catch (e: Exception) {
                directory.deleteRecursively()
                throw e
            }
        }
        try {
            if (save) {
                pendingSave = file
                saveAttachment.launch(file.name)
            } else {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase(Locale.ROOT))
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mimeType ?: "application/octet-stream")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            }
        } catch (e: Exception) {
            pendingSave = null
            withContext(Dispatchers.IO) { file.parentFile?.deleteRecursively() }
            throw e
        }
    }

    val scroll = rememberLazyListState()
    LaunchedEffect(folder, selected, showStaged) { scroll.scrollToItem(0) }
    val enabled = !busy && pendingSave == null

    BotDialog(
        onDismissRequest = { if (enabled) close() },
        title = selected?.let { entry ->
            entry.subject.ifBlank { stringResource(R.string.bot_connections_no_subject) }
        } ?: stringResource(R.string.bot_mail_title),
        text = {
            LazyColumn(state = scroll, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                error?.let { id -> item { MiuixText(stringResource(id), color = MaterialTheme.colorScheme.error) } }
                when {
                    account == null && !busy && error == null -> item {
                        MiuixText(stringResource(R.string.bot_connections_configure_mail))
                    }
                    selected != null -> {
                        item { MiuixText(selected?.from.orEmpty(), style = MaterialTheme.typography.labelMedium) }
                        body?.let { content ->
                            item {
                                SelectionContainer {
                                    MiuixText(content.text.ifBlank { stringResource(R.string.bot_connections_no_body) })
                                }
                            }
                            if (content.attachments.isNotEmpty()) item { MiuixText(stringResource(R.string.bot_mail_attachments)) }
                            items(content.attachments.size) { index ->
                                val attachment = content.attachments[index]
                                Column {
                                    MiuixText(attachment.name, style = MaterialTheme.typography.bodyMedium)
                                    if (attachment.size >= 0) MiuixText(
                                        stringResource(R.string.bot_mail_reported_size, attachment.size),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    Row {
                                        BotButton(enabled = enabled, onClick = { download(index, attachment, false) }) {
                                            MiuixText(stringResource(R.string.bot_mail_open))
                                        }
                                        BotButton(enabled = enabled, onClick = { download(index, attachment, true) }) {
                                            MiuixText(stringResource(R.string.bot_connections_save))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    showStaged -> {
                        item { MiuixText(stringResource(R.string.bot_mail_stage_hint)) }
                        items(staged, key = { it.id }) { file ->
                            Column {
                                MiuixText(file.name)
                                BotButton(enabled = enabled, onClick = {
                                    run {
                                        val mailFiles = files(currentAccount())
                                        mailFiles.remove(file.reference)
                                        staged = mailFiles.list()
                                    }
                                }) { MiuixText(stringResource(R.string.bot_mail_remove)) }
                            }
                        }
                        item {
                            BotButton(enabled = enabled && staged.size < BotMailbox.OUTGOING_ATTACHMENTS, onClick = {
                                pickAttachment.launch(arrayOf("*/*"))
                            }) { MiuixText(stringResource(R.string.bot_mail_add_attachment)) }
                        }
                    }
                    account != null -> {
                        item {
                            Box {
                                BotButton(enabled = enabled, onClick = { menuOpen = true }) { MiuixText(folderLabel(folder)) }
                                BotMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    for (target in folders) {
                                        BotMenuItem(text = { MiuixText(folderLabel(target)) }, onClick = {
                                            menuOpen = false
                                            if (target != folder) run { load(target) }
                                        })
                                    }
                                }
                            }
                            BotButton(enabled = enabled, onClick = { showStaged = true }) {
                                MiuixText(stringResource(R.string.bot_mail_outgoing_attachments))
                            }
                        }
                        if (entries.isEmpty() && !busy && error == null) item {
                            MiuixText(stringResource(R.string.bot_mail_empty_folder))
                        }
                        items(entries, key = { it.uid }) { entry ->
                            OutlinedCard(enabled = enabled, onClick = {
                                run {
                                    selected = entry
                                    body = BotMailbox.read(currentAccount(), requireNotNull(page).validity, entry.uid, folder.name)
                                }
                            }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp)) {
                                    MiuixText(entry.subject.ifBlank { stringResource(R.string.bot_connections_no_subject) })
                                    MiuixText(entry.from, style = MaterialTheme.typography.labelMedium)
                                    MiuixText(entry.date, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (page?.next != null) item {
                            BotButton(enabled = enabled, onClick = { run { load(folder, older = true) } }) {
                                MiuixText(stringResource(R.string.bot_mail_older))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { BotButton(enabled = enabled, onClick = close) { MiuixText(stringResource(R.string.cancel)) } },
        dismissButton = {
            if (selected != null || showStaged) BotButton(enabled = enabled, onClick = {
                selected = null
                body = null
                showStaged = false
                error = null
            }) { MiuixText(stringResource(R.string.back)) }
            else BotButton(enabled = enabled, onClick = { run { refresh() } }) {
                MiuixText(stringResource(R.string.bot_connections_refresh))
            }
        },
    )
}

@Composable
private fun folderLabel(folder: MailFolder): String = when {
    folder.name == BotMailbox.INBOX -> stringResource(R.string.bot_connections_inbox)
    folder.sent -> stringResource(R.string.bot_mail_sent_folder, folder.name)
    else -> folder.name
}
