// Adapted from the Bot mode upstream project, src/components/bot-settings/MemorySection.tsx, src/locales/en.json, src/locales/zh.json,
// Copyright 2026 Milind Soni and upstream contributors, Apache License 2.0
// (see the license and attribution in third_party/). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.botmode.memory.BotMemoryCaps
import com.clma.app.data.botmode.memory.BotMemoryOrganizer
import com.clma.app.data.botmode.memory.BotMemoryStore
import com.clma.app.data.botmode.memory.BotMemoryWorker
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.model.isBot
import com.clma.app.service.ChatService
import com.clma.app.ui.components.miuix.MiuixPageScaffold
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.bot.BotDialog
import com.clma.app.ui.pages.bot.BotTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import org.koin.compose.koinInject
import java.text.DateFormat
import java.util.Date
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText

private data class MemoryOverview(
    val index: String,
    val topics: List<String>,
    val logs: List<String>,
    val automatic: Boolean,
    val lastOrganized: Long?,
)

private fun BotMemoryStore.overview() = MemoryOverview(index(), topics(), logs(), upkeepEnabled(), lastOrganized())

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BotMemoryPage(botId: String) {
    val context = LocalContext.current.applicationContext
    val nav = LocalNavController.current
    val chatService = koinInject<ChatService>()
    val settingsStore = koinInject<SettingsStore>()
    val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val id = remember(botId) { Uuid.parse(botId) }
    val bot = settings.assistants.firstOrNull { it.id == id && it.isBot } ?: return
    val store = remember(botId) { BotMemoryStore(context.filesDir, botId) }
    val scope = rememberCoroutineScope()
    var overview by remember(botId) { mutableStateOf<MemoryOverview?>(null) }
    var draft by rememberSaveable(botId) { mutableStateOf<String?>(null) }
    var baseline by rememberSaveable(botId) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var organizing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var opened by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deleteTopic by remember { mutableStateOf<String?>(null) }

    suspend fun refresh(resetDraft: Boolean) {
        val loaded = withContext(Dispatchers.IO) { chatService.loadBotMemory(id).overview() }
        overview = loaded
        if (resetDraft || draft == null) {
            baseline = loaded.index
            draft = loaded.index
        }
    }

    fun perform(action: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = R.string.bot_memory_error
            } finally {
                busy = false
                organizing = false
            }
        }
    }

    LaunchedEffect(botId) { perform { refresh(false) } }

    MiuixPageScaffold(
        title = stringResource(R.string.bot_memory_title),
        navigationIcon = {
            MiuixIconButton(onClick = { nav.popBackStack() }) {
                MiuixIcon(HugeIcons.ArrowLeft01, contentDescription = stringResource(R.string.back))
            }
        },
    ) { padding ->
        val info = overview
        val text = draft.orEmpty()
        val dirty = draft != baseline
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                MiuixCard(Modifier.fillMaxWidth()) {
                    val label = stringResource(R.string.bot_memory_enabled)
                    BasicComponent(
                        title = label,
                        endActions = {
                            MiuixSwitch(
                                checked = bot.enableMemory,
                                enabled = !busy,
                                modifier = Modifier.semantics { contentDescription = label },
                                onCheckedChange = { enabled ->
                                    perform {
                                        settingsStore.update { s ->
                                            s.copy(assistants = s.assistants.map {
                                                if (it.id == id && it.isBot) it.copy(enableMemory = enabled) else it
                                            })
                                        }
                                    }
                                },
                            )
                        },
                    )
                }
            }
            if (info == null) {
                item {
                    error?.let { MiuixText(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    BotButton(enabled = !busy, onClick = { perform { refresh(false) } }) {
                        MiuixText(stringResource(R.string.bot_memory_reload))
                    }
                }
                return@LazyColumn
            }
            item {
                SmallTitle("MEMORY.md", insideMargin = PaddingValues(vertical = 8.dp))
                val bytes = remember(text) { BotMemoryCaps.bytes(text) }
                val lines = remember(text) { if (text.isEmpty()) 0 else text.trimEnd('\n').lines().size }
                MiuixText(stringResource(R.string.bot_memory_capacity, lines, BotMemoryCaps.INDEX_LINES, bytes, BotMemoryCaps.INDEX_BYTES))
                BotTextField(
                    value = text,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    enabled = !busy,
                    minLines = 5,
                    placeholder = stringResource(R.string.bot_memory_placeholder),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BotButton(enabled = dirty && !busy, onClick = {
                        perform {
                            val expected = checkNotNull(baseline)
                            when {
                                BotMemoryCaps.bytes(text) > BotMemoryCaps.FILE_BYTES -> error = R.string.bot_memory_too_large
                                withContext(Dispatchers.IO) {
                                    try {
                                        store.saveIndex(text, expected)
                                        false
                                    } catch (_: IllegalStateException) {
                                        true
                                    }
                                } -> error = R.string.bot_memory_conflict
                                else -> refresh(true)
                            }
                        }
                    }) { MiuixText(stringResource(R.string.bot_memory_save)) }
                    BotButton(enabled = !busy, onClick = { perform { refresh(true) } }) {
                        MiuixText(stringResource(R.string.bot_memory_reload))
                    }
                }
                error?.let { MiuixText(stringResource(it), color = MaterialTheme.colorScheme.error) }
                MiuixHorizontalDivider()
                SmallTitle(stringResource(R.string.bot_memory_topics), insideMargin = PaddingValues(vertical = 8.dp))
                if (info.topics.isEmpty()) MiuixText(stringResource(R.string.bot_memory_empty))
            }
            items(info.topics, key = { "topic/$it" }) { name ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BotButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = {
                        perform { opened = "$name.md" to withContext(Dispatchers.IO) { store.readTopic(name) } }
                    }) { MiuixText("$name.md") }
                    BotButton(enabled = !busy, onClick = { deleteTopic = name }) {
                        MiuixText(stringResource(R.string.bot_memory_delete))
                    }
                }
            }
            item {
                MiuixHorizontalDivider()
                SmallTitle(stringResource(R.string.bot_memory_logs), insideMargin = PaddingValues(vertical = 8.dp))
                MiuixText(stringResource(R.string.bot_memory_recent_hint))
                if (info.logs.isEmpty()) MiuixText(stringResource(R.string.bot_memory_empty))
            }
            items(info.logs, key = { "log/$it" }) { day ->
                BotButton(enabled = !busy, onClick = {
                    perform { opened = day to withContext(Dispatchers.IO) { store.readLog(day) } }
                }) { MiuixText(day) }
            }
            item {
                MiuixHorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MiuixText(stringResource(R.string.bot_memory_auto))
                        MiuixText(stringResource(R.string.bot_memory_auto_hint), style = MaterialTheme.typography.bodySmall)
                    }
                    MiuixSwitch(checked = info.automatic, enabled = !busy, onCheckedChange = { enabled ->
                        perform {
                            withContext(Dispatchers.IO) {
                                store.setUpkeepEnabled(enabled)
                                BotMemoryWorker.schedule(context, id, enabled)
                            }
                            refresh(false)
                        }
                    })
                }
                MiuixText(info.lastOrganized?.let {
                    stringResource(R.string.bot_memory_last, DateFormat.getDateTimeInstance().format(Date(it)))
                } ?: stringResource(R.string.bot_memory_never))
                BotButton(enabled = !busy && !dirty, onClick = {
                    organizing = true
                    perform {
                        BotMemoryOrganizer.run(id)
                        refresh(true)
                    }
                }) {
                    MiuixText(stringResource(if (organizing) R.string.bot_memory_organizing else R.string.bot_memory_organize))
                }
            }
        }
    }

    opened?.let { (name, content) ->
        BotDialog(
            onDismissRequest = { opened = null },
            title = name,
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 440.dp)) {
                    items(content.lines()) { MiuixText(it.ifEmpty { " " }) }
                }
            },
            confirmButton = {
                BotButton(onClick = { opened = null }) { MiuixText(stringResource(R.string.back)) }
            },
        )
    }
    deleteTopic?.let { name ->
        BotDialog(
            onDismissRequest = { deleteTopic = null },
            title = stringResource(R.string.bot_memory_confirm_delete, "$name.md"),
            confirmButton = {
                BotButton(onClick = {
                    deleteTopic = null
                    perform {
                        withContext(Dispatchers.IO) { store.deleteTopic(name) }
                        refresh(false)
                    }
                }) { MiuixText(stringResource(R.string.bot_memory_delete)) }
            },
            dismissButton = {
                BotButton(onClick = { deleteTopic = null }) { MiuixText(stringResource(R.string.bot_home_cancel)) }
            },
        )
    }
}
