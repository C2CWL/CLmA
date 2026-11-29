// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/EmailMailbox.tsx, src/components/XCard.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.LinearProgressIndicator as MaterialLinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.botmode.connections.BotConnectionStore
import com.clma.app.data.botmode.connections.BotMailAccount
import com.clma.app.data.botmode.connections.BotMailbox
import com.clma.app.data.botmode.connections.MailEntry
import com.clma.app.data.botmode.connections.MailPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixLinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotConnectionSettings(botId: String) {
    var dialog by remember(botId) { mutableStateOf(0) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BotButton(onClick = { dialog = 1 }) { MiuixText(stringResource(R.string.bot_connections_mail)) }
        BotButton(onClick = { dialog = 2 }) { MiuixText(stringResource(R.string.bot_connections_x)) }
    }
    when (dialog) {
        1 -> BotConnectionEditor(botId, mail = true) { dialog = 0 }
        2 -> BotConnectionEditor(botId, mail = false) { dialog = 0 }
    }
    BotBrowserIdentitySettings(botId)
}

@Composable
private fun BotConnectionEditor(botId: String, mail: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val store = remember(botId, context) { BotConnectionStore(context, botId) }
    val scope = rememberCoroutineScope()
    var connected by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var secret by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var imapHost by remember { mutableStateOf("") }
    var smtpHost by remember { mutableStateOf("") }
    var imapPort by remember { mutableStateOf("993") }
    var smtpPort by remember { mutableStateOf("465") }
    var imapTls by remember { mutableStateOf(false) }
    var smtpTls by remember { mutableStateOf(false) }

    LaunchedEffect(store) {
        try {
            if (mail) {
                val account = withContext(Dispatchers.IO) { store.mail() }
                if (account != null) {
                    connected = true
                    address = account.address
                    username = account.username
                    imapHost = account.imapHost
                    smtpHost = account.smtpHost
                    imapPort = account.imapPort.toString()
                    smtpPort = account.smtpPort.toString()
                    imapTls = account.imapStartTls
                    smtpTls = account.smtpStartTls
                }
            } else {
                connected = withContext(Dispatchers.IO) { store.xToken() != null }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            busy = false
        }
    }

    fun update(disconnect: Boolean) {
        busy = true
        failed = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    when {
                        disconnect && mail -> store.disconnectMail()
                        disconnect -> store.disconnectX()
                        mail -> {
                            val account = BotMailAccount(
                                address = address.trim(),
                                username = username.trim().ifEmpty { address.trim() },
                                password = secret,
                                imapHost = imapHost.trim(),
                                imapPort = imapPort.toInt(),
                                smtpHost = smtpHost.trim(),
                                smtpPort = smtpPort.toInt(),
                                imapStartTls = imapTls,
                                smtpStartTls = smtpTls,
                            )
                            account.validate()
                            BotMailbox.inbox(account)
                            store.saveMail(account)
                        }
                        else -> store.saveX(secret.trim())
                    }
                }
                close()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }

    BotDialog(
        onDismissRequest = { if (!busy) close() },
        title = stringResource(if (mail) R.string.bot_connections_mail else R.string.bot_connections_x),
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (connected) MiuixText(stringResource(R.string.bot_connections_connected))
                if (busy) MiuixLinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) MiuixText(stringResource(R.string.bot_connections_failed), color = MaterialTheme.colorScheme.error)
                if (mail) {
                    ConnectionField(address, { address = it }, R.string.bot_connections_address, busy)
                    ConnectionField(username, { username = it }, R.string.bot_connections_username, busy)
                }
                BotTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = stringResource(if (mail) R.string.bot_connections_password else R.string.bot_connections_x_token),
                    enabled = !busy,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                if (mail) {
                    ConnectionField(imapHost, { imapHost = it }, R.string.bot_connections_imap, busy)
                    ConnectionField(imapPort, { imapPort = it }, R.string.bot_connections_port, busy)
                    StartTlsOption(imapTls, busy) { imapTls = it }
                    ConnectionField(smtpHost, { smtpHost = it }, R.string.bot_connections_smtp, busy)
                    ConnectionField(smtpPort, { smtpPort = it }, R.string.bot_connections_port, busy)
                    StartTlsOption(smtpTls, busy) { smtpTls = it }
                }
            }
        },
        confirmButton = {
            BotButton(enabled = !busy && secret.isNotBlank(), onClick = { update(false) }) {
                MiuixText(stringResource(R.string.bot_connections_save))
            }
        },
        dismissButton = {
            if (connected) {
                BotButton(enabled = !busy, onClick = { update(true) }) {
                    MiuixText(stringResource(R.string.bot_connections_disconnect))
                }
            }
            BotButton(enabled = !busy, onClick = close) { MiuixText(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun ConnectionField(value: String, change: (String) -> Unit, label: Int, busy: Boolean) {
    BotTextField(
        value, change, label = stringResource(label),
        enabled = !busy, singleLine = true,
    )
}

@Composable
private fun StartTlsOption(checked: Boolean, busy: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        BotCheckbox(checked, change, enabled = !busy)
        MiuixText(stringResource(if (checked) R.string.bot_connections_starttls else R.string.bot_connections_tls))
    }
}

@Composable
internal fun BotInboxDialog(botId: String, close: () -> Unit) {
    val context = LocalContext.current
    var account by remember { mutableStateOf<BotMailAccount?>(null) }
    var page by remember { mutableStateOf<MailPage?>(null) }
    var selected by remember { mutableStateOf<MailEntry?>(null) }
    var body by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(botId, refresh, selected) {
        busy = true
        failed = false
        body = null
        try {
            val current = withContext(Dispatchers.IO) { BotConnectionStore(context, botId).mail() }
            val entry = selected
            if (entry == null) {
                account = current
                page = current?.let { BotMailbox.inbox(it) }
            } else {
                require(current != null && current.id == account?.id)
                body = BotMailbox.read(current, requireNotNull(page).validity, entry.uid)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            busy = false
        }
    }

    MaterialAlertDialog(
        onDismissRequest = close,
        title = { MaterialText(selected?.subject ?: stringResource(R.string.bot_connections_inbox)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    busy -> MaterialLinearProgressIndicator(Modifier.fillMaxWidth())
                    failed -> MaterialText(stringResource(R.string.bot_connections_failed))
                    account == null -> MaterialText(stringResource(R.string.bot_connections_configure_mail))
                    selected != null -> {
                        selected?.let { MaterialText(it.from, style = MaterialTheme.typography.labelMedium) }
                        MaterialText(body.orEmpty().ifBlank { stringResource(R.string.bot_connections_no_body) })
                    }
                    page?.entries.isNullOrEmpty() -> MaterialText(stringResource(R.string.bot_connections_no_mail))
                    else -> page?.entries?.forEach { entry ->
                        OutlinedCard(onClick = { selected = entry }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp)) {
                                MaterialText(entry.subject.ifBlank { stringResource(R.string.bot_connections_no_subject) })
                                MaterialText(entry.from, style = MaterialTheme.typography.labelMedium)
                                MaterialText(entry.date, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { MaterialTextButton(onClick = close) { MaterialText(stringResource(R.string.cancel)) } },
        dismissButton = {
            if (selected != null) MaterialTextButton(onClick = { selected = null }) { MaterialText(stringResource(R.string.back)) }
            else MaterialTextButton(enabled = !busy, onClick = { refresh++ }) { MaterialText(stringResource(R.string.bot_connections_refresh)) }
        },
    )
}
