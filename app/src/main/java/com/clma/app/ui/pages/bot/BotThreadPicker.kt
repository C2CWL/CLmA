// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/HeaderThreadTabs.tsx, src/components/ThreadSwitcherPill.tsx, src/components/ThreadCleanupSettings.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.botmode.threads.BotThreadState
import com.clma.app.data.model.Conversation
import com.clma.app.service.ChatService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotThreadPicker(
    botId: Uuid,
    currentId: Uuid?,
    onOpen: (Uuid) -> Unit,
    onDismiss: () -> Unit,
) {
    val service: ChatService = koinInject()
    val threads = service.botThreads
    val source = remember(threads, botId) { threads.observe(botId) }
    val data by source.collectAsStateWithLifecycle(initialValue = emptyList<Conversation>() to BotThreadState())
    val (conversations, state) = data
    val main = state.mainThread(botId, conversations)?.id
    val scope = rememberCoroutineScope()
    var selectedId by remember { mutableStateOf<Uuid?>(null) }
    var showRetention by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val untitled = stringResource(R.string.bot_info_untitled_conversation)
    val newTitle = stringResource(R.string.bot_info_new_topic)

    fun perform(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            try {
                operation()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }

    val selected = conversations.find { it.id == selectedId }
    if (showCreate) {
        var title by remember { mutableStateOf("") }
        BotDialog(
            onDismissRequest = { if (!busy) showCreate = false },
            title = newTitle,
            text = {
                Column {
                    BotTextField(
                        value = title,
                        onValueChange = { title = it.take(120) },
                        label = stringResource(R.string.bot_threads_new_title),
                        placeholder = newTitle,
                        singleLine = true,
                    )
                    if (failed) ThreadActionError()
                }
            },
            confirmButton = {
                BotButton(enabled = !busy && title.none(Char::isISOControl), onClick = {
                    perform {
                        val id = threads.create(botId, title.ifBlank { newTitle })
                        onDismiss()
                        onOpen(id)
                    }
                }) { MiuixText(stringResource(R.string.bot_threads_open)) }
            },
            dismissButton = {
                BotButton(enabled = !busy, onClick = { showCreate = false }) {
                    MiuixText(stringResource(R.string.cancel))
                }
            },
        )
    } else if (showRetention) {
        val existing = state.retentionDays[botId.toString()]
        var days by remember(existing) { mutableStateOf(existing?.toString().orEmpty()) }
        val valid = days.isEmpty() || days.toIntOrNull()?.let { it in 1..3650 } == true
        BotDialog(
            onDismissRequest = { if (!busy) showRetention = false },
            title = stringResource(R.string.bot_threads_retention),
            text = {
                Column {
                    MiuixText(stringResource(R.string.bot_threads_retention_help))
                    BotTextField(
                        value = days,
                        onValueChange = { days = it },
                        label = stringResource(R.string.bot_threads_retention_days),
                        isError = !valid,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    if (!valid) MiuixText(stringResource(R.string.bot_threads_retention_invalid))
                    if (failed) ThreadActionError()
                }
            },
            confirmButton = {
                BotButton(enabled = valid && !busy, onClick = {
                    perform {
                        threads.setRetention(botId, days.toIntOrNull())
                        showRetention = false
                    }
                }) { MiuixText(stringResource(R.string.bot_threads_save)) }
            },
            dismissButton = {
                BotButton(enabled = !busy, onClick = { showRetention = false }) {
                    MiuixText(stringResource(R.string.cancel))
                }
            },
        )
    } else if (selected != null) {
        val archived = state.isArchived(selected)
        BotDialog(
            onDismissRequest = { if (!busy) selectedId = null },
            title = selected.title.ifBlank { untitled },
            text = {
                Column {
                    if (!archived && selected.id != main) {
                        BotButton(enabled = !busy, onClick = {
                            perform {
                                threads.setMain(botId, selected.id)
                                selectedId = null
                            }
                        }) { MiuixText(stringResource(R.string.bot_threads_set_main)) }
                    }
                    BotButton(enabled = !busy, onClick = {
                        perform {
                            threads.setArchived(botId, selected.id, !archived)
                            selectedId = null
                        }
                    }) {
                        MiuixText(stringResource(if (archived) R.string.bot_threads_restore else R.string.bot_threads_archive))
                    }
                    if (failed) ThreadActionError()
                }
            },
            confirmButton = {
                BotButton(enabled = !busy, onClick = {
                    onDismiss()
                    if (selected.id != currentId) onOpen(selected.id)
                }) { MiuixText(stringResource(R.string.bot_threads_open)) }
            },
            dismissButton = {
                BotButton(enabled = !busy, onClick = { selectedId = null }) {
                    MiuixText(stringResource(R.string.back))
                }
            },
        )
    } else {
        BotDialog(
            onDismissRequest = { if (!busy) onDismiss() },
            title = stringResource(R.string.bot_threads_title),
            text = {
                Column {
                    val ordered = conversations.sortedWith(
                        compareBy<Conversation> { state.isArchived(it) }
                            .thenBy { it.id != main }
                            .thenByDescending { it.updateAt },
                    )
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(ordered, key = { it.id.toString() }) { conversation ->
                            val label = when {
                                state.isArchived(conversation) -> R.string.bot_threads_archived
                                conversation.id == main -> R.string.bot_threads_main
                                conversation.id == currentId -> R.string.bot_info_current_conversation
                                else -> null
                            }
                            ListItem(
                                headlineContent = {
                                    BotButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !busy,
                                        onClick = {
                                            onDismiss()
                                            if (conversation.id != currentId) onOpen(conversation.id)
                                        },
                                    ) {
                                        MiuixText(conversation.title.ifBlank { untitled }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                },
                                supportingContent = if (label == null) null else ({ MiuixText(stringResource(label)) }),
                                trailingContent = {
                                    BotButton(enabled = !busy, onClick = {
                                        failed = false
                                        selectedId = conversation.id
                                    }) { MiuixText(stringResource(R.string.bot_threads_manage)) }
                                },
                            )
                        }
                    }
                    BotButton(enabled = !busy, onClick = {
                        failed = false
                        showRetention = true
                    }) { MiuixText(stringResource(R.string.bot_threads_retention)) }
                    if (failed) ThreadActionError()
                }
            },
            confirmButton = {
                BotButton(enabled = !busy, onClick = {
                    failed = false
                    showCreate = true
                }) { MiuixText(newTitle) }
            },
            dismissButton = {
                BotButton(enabled = !busy, onClick = onDismiss) { MiuixText(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun ThreadActionError() {
    MiuixText(stringResource(R.string.bot_threads_action_error), color = MaterialTheme.colorScheme.error)
}
