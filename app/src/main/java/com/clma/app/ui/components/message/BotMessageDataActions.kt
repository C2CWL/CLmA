// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/data/DataPanel.tsx, src/components/data/SqlEditor.tsx, src/components/data/DataChart.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.components.message

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.botmode.data.BotDataCard
import com.clma.app.data.botmode.data.BotDataFiles
import com.clma.app.data.botmode.data.BotDataFormats
import com.clma.app.data.botmode.data.BotDataSource
import com.clma.app.data.botmode.data.BotDataSql
import com.clma.app.data.botmode.data.BotDataTable
import com.clma.app.data.model.Conversation
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.components.ui.ChatActionButton
import com.clma.app.ui.components.ui.ChatActionFilterButton
import com.clma.app.ui.components.ui.ChatActionMenu
import com.clma.app.ui.components.ui.ChatActionMenuItem
import com.clma.app.ui.components.ui.ChatActionTextField
import com.clma.app.ui.theme.LocalChatFontFamily
import com.clma.app.ui.theme.rememberChatFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalBotDataConversation = compositionLocalOf<Conversation?> { null }

@Composable
internal fun BotConversationDataAction() {
    val conversation = LocalBotDataConversation.current ?: return
    var open by rememberSaveable(conversation.id, conversation.assistantId) { mutableStateOf(false) }
    val font = LocalChatFontFamily.current ?: rememberChatFontFamily(LocalSettings.current.displaySetting)
    TextButton(onClick = { open = true }) { Text(stringResource(R.string.bot_data_title), fontFamily = font) }
    if (open) BotDataWorkbench(conversation) { open = false }
}

@Composable
internal fun BotMessageDataActions(tools: List<UIMessagePart.Tool>) {
    val conversation = LocalBotDataConversation.current
    val cards = remember(tools) { tools.mapNotNull { tool -> BotDataCard.fromTool(tool)?.let { tool.toolCallId to it } } }
    cards.forEach { (id, card) ->
        key(id) {
            var open by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { open = true }) {
                Text(card.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.bot_data_open))
            }
            if (open) BotDataWorkbench(conversation, id to card) { open = false }
        }
    }
}

@Composable
private fun BotDataWorkbench(
    conversation: Conversation?,
    seed: Pair<String, BotDataCard>? = null,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val fontFamily = LocalChatFontFamily.current ?: rememberChatFontFamily(LocalSettings.current.displaySetting)
    val botId = conversation?.assistantId?.toString()
    val conversationId = conversation?.id?.toString()
    // Keep the SQL table aliases stable while the workbench is open.
    val cards = remember(conversation?.id, seed) {
        val found = conversation?.messageNodes.orEmpty().flatMap { node ->
            val message = node.messages.getOrNull(node.selectIndex)
            if (message?.role != MessageRole.ASSISTANT) emptyList()
            else message.getTools().mapNotNull { tool ->
                BotDataCard.fromTool(tool)?.let { tool.toolCallId to it }
            }
        }
        val available = if (seed != null && found.none { it.first == seed.first }) found + seed else found
        available.mapIndexed { index, (id, card) -> BotDataSource("card_${index + 1}", card, id) }
    }
    var imports by remember { mutableStateOf(emptyList<BotDataSource>()) }
    var loadingImports by remember { mutableStateOf(conversation != null) }
    var selected by rememberSaveable { mutableStateOf(cards.firstOrNull { it.toolId == seed?.first }?.name) }
    val sources = cards + imports
    val active = sources.firstOrNull { it.name == selected } ?: sources.firstOrNull()
    var filter by rememberSaveable { mutableStateOf("") }
    var chart by rememberSaveable { mutableStateOf(seed?.second?.chart ?: (cards.firstOrNull()?.card?.chart == true)) }
    var showSql by rememberSaveable { mutableStateOf(false) }
    var sql by rememberSaveable { mutableStateOf("SELECT * FROM data") }
    var result by remember { mutableStateOf<BotDataTable?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf<Job?>(null) }
    var transferring by remember { mutableStateOf(false) }
    var exportMenu by remember { mutableStateOf(false) }
    val table = result ?: active?.card?.table
    val filtered = remember(table, filter) {
        table?.copy(rows = if (filter.isBlank()) table.rows else table.rows.filter { row ->
            row.any { it?.toString()?.contains(filter, ignoreCase = true) == true }
        })
    }
    val queryFailed = stringResource(R.string.bot_data_query_failed)
    val importFailed = stringResource(R.string.bot_data_import_failed)
    val importLimit = stringResource(R.string.bot_data_import_limit, BotDataFiles.IMPORT_LIMIT)
    val loadFailed = stringResource(R.string.bot_data_load_failed)
    val exportFailed = stringResource(R.string.bot_data_export_failed)
    val copyFailed = stringResource(R.string.bot_data_copy_failed)
    val shareTitle = stringResource(R.string.bot_data_share_csv)
    val displayName = stringResource(R.string.bot_data_csv_filename)
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    val bodyStyle = MaterialTheme.typography.bodyLarge
    val editorStyle = bodyStyle.copy(fontFamily = fontFamily)

    fun transfer(errorMessage: String, action: suspend () -> Unit) {
        transferring = true
        failure = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failure = errorMessage
            } finally {
                transferring = false
            }
        }
    }

    LaunchedEffect(botId, conversationId) {
        try {
            if (botId != null && conversationId != null) imports = BotDataFiles.load(context, botId, conversationId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = loadFailed
        } finally {
            loadingImports = false
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && botId != null && conversationId != null) {
            transfer(importFailed) {
                imports = BotDataFiles.importFile(context, botId, conversationId, uri)
                selected = imports.last().name
                result = null
                filter = ""
                chart = false
            }
        }
    }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val snapshot = pendingExport
        pendingExport = null
        if (uri != null) {
            if (snapshot == null) failure = exportFailed
            else transfer(exportFailed) { BotDataFiles.saveCsv(context, uri, snapshot) }
        }
    }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MiuixSurface(Modifier.fillMaxSize(), color = MiuixTheme.colorScheme.surface) {
            ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(fontFamily = fontFamily)) {
                Column(
                    Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        MiuixText(
                            stringResource(R.string.bot_data_title), Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge, fontFamily = fontFamily,
                        )
                        ChatActionButton(onClick = dismiss) { MiuixText(stringResource(R.string.bot_data_close), fontFamily = fontFamily) }
                    }
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (botId != null) {
                            ChatActionButton(
                                enabled = running == null && !transferring && !loadingImports,
                                onClick = {
                                    if (imports.size >= BotDataFiles.IMPORT_LIMIT) failure = importLimit
                                    else importFile.launch(arrayOf("*/*"))
                                },
                            ) { MiuixText(stringResource(R.string.bot_data_import), fontFamily = fontFamily) }
                        }
                        if (active != null) BotDataPicker(
                            label = stringResource(R.string.bot_data_sources),
                            options = sources.map { source ->
                                source.card.title?.takeIf { it.isNotBlank() }?.let { "${source.name} · $it" } ?: source.name
                            },
                            current = sources.indexOf(active),
                            enabled = running == null && !transferring,
                            fontFamily = fontFamily,
                            onSelect = {
                                selected = sources[it].name
                                result = null
                                failure = null
                                filter = ""
                                chart = sources[it].card.chart
                            },
                        )
                        if (filtered != null) {
                            Box {
                                ChatActionButton(enabled = !transferring, onClick = { exportMenu = true }) {
                                    MiuixText(stringResource(R.string.bot_data_export), fontFamily = fontFamily)
                                }
                                ChatActionMenu(exportMenu, { exportMenu = false }) {
                                    ChatActionMenuItem(
                                        text = { MiuixText(stringResource(R.string.bot_data_save_csv), fontFamily = fontFamily) },
                                        onClick = {
                                            exportMenu = false
                                            transfer(exportFailed) {
                                                pendingExport = BotDataFiles.stageCsv(context, filtered).name
                                                saveFile.launch(displayName)
                                            }
                                        },
                                    )
                                    ChatActionMenuItem(
                                        text = { MiuixText(shareTitle, fontFamily = fontFamily) },
                                        onClick = {
                                            exportMenu = false
                                            transfer(exportFailed) {
                                                val file = BotDataFiles.stageCsv(context, filtered)
                                                val uri = FileProvider.getUriForFile(
                                                    context, "${context.packageName}.fileprovider", file, displayName,
                                                )
                                                val intent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/csv"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    clipData = ClipData.newUri(context.contentResolver, displayName, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(intent, shareTitle))
                                            }
                                        },
                                    )
                                    ChatActionMenuItem(
                                        text = { MiuixText(stringResource(R.string.bot_data_copy_markdown), fontFamily = fontFamily) },
                                        onClick = {
                                            exportMenu = false
                                            transfer(copyFailed) {
                                                val markdown = withContext(Dispatchers.Default) { BotDataFormats.markdown(filtered) }
                                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(displayName, markdown)))
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    failure?.let { MiuixText(it, color = MiuixTheme.colorScheme.error, fontFamily = fontFamily, maxLines = 3) }
                    if (active == null || filtered == null || table == null) {
                        MiuixText(stringResource(if (loadingImports || transferring) R.string.bot_data_loading else R.string.bot_data_empty), fontFamily = fontFamily)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChatActionFilterButton(!chart, { chart = false }, { MiuixText(stringResource(R.string.bot_data_table), fontFamily = fontFamily) })
                            ChatActionFilterButton(chart, { chart = true }, { MiuixText(stringResource(R.string.bot_data_chart), fontFamily = fontFamily) })
                            ChatActionFilterButton(showSql, { showSql = !showSql }, { MiuixText(stringResource(R.string.bot_data_sql), fontFamily = fontFamily) })
                        }
                        if (showSql) {
                            ChatActionTextField(
                                value = sql,
                                onValueChange = { sql = it.take(8_000) },
                                label = stringResource(R.string.bot_data_sql),
                                supportingText = { MiuixText(stringResource(R.string.bot_data_sources_hint), fontFamily = fontFamily) },
                                textStyle = editorStyle,
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 3,
                            )
                            Row {
                                ChatActionButton(
                                    enabled = running == null && !loadingImports && !transferring && sql.isNotBlank(),
                                    onClick = {
                                        val statement = sql
                                        running = scope.launch {
                                            failure = null
                                            try {
                                                result = BotDataSql.query(
                                                    sources.associate { it.name to it.card.table },
                                                    active.name,
                                                    statement,
                                                )
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (error: Exception) {
                                                failure = error.localizedMessage?.take(300)?.ifBlank { queryFailed } ?: queryFailed
                                            } finally {
                                                running = null
                                            }
                                        }
                                    },
                                ) { MiuixText(stringResource(R.string.bot_data_run), fontFamily = fontFamily) }
                                if (running != null) {
                                    ChatActionButton(onClick = { running?.cancel() }) {
                                        MiuixText(stringResource(R.string.bot_data_cancel), fontFamily = fontFamily)
                                    }
                                } else if (result != null) {
                                    ChatActionButton(onClick = { result = null; failure = null }) {
                                        MiuixText(stringResource(R.string.bot_data_reset), fontFamily = fontFamily)
                                    }
                                }
                            }
                        }
                        ChatActionTextField(
                            value = filter,
                            onValueChange = { filter = it },
                            label = stringResource(R.string.bot_data_filter),
                            textStyle = editorStyle,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        MiuixText(
                            stringResource(R.string.bot_data_counts, filtered.rows.size, table.rows.size, table.columns.size),
                            style = MaterialTheme.typography.bodySmall, fontFamily = fontFamily,
                        )
                        if (table.truncated) MiuixText(stringResource(R.string.bot_data_truncated), fontFamily = fontFamily)
                        CompositionLocalProvider(LocalChatFontFamily provides fontFamily) {
                            if (chart) BotDataChart(filtered.columns, filtered.rows, Modifier.weight(1f))
                            else BotDataGrid(filtered.columns, filtered.rows, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BotDataPicker(
    label: String,
    options: List<String>,
    current: Int,
    enabled: Boolean = true,
    fontFamily: FontFamily? = LocalChatFontFamily.current,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ChatActionButton(enabled = enabled, onClick = { expanded = true }) {
            MiuixText("$label · ${options[current]}", Modifier.widthIn(max = 190.dp), fontFamily = fontFamily, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        ChatActionMenu(expanded, { expanded = false }) {
            options.forEachIndexed { index, option ->
                ChatActionMenuItem(
                    text = { MiuixText(option, fontFamily = fontFamily) },
                    onClick = { expanded = false; onSelect(index) },
                )
            }
        }
    }
}

@Composable
private fun BotDataGrid(columns: List<String>, rows: List<List<Any?>>, modifier: Modifier) {
    val cellWidth = 144.dp
    val fontFamily = LocalChatFontFamily.current
    LazyColumn(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).width(cellWidth * columns.size)) {
        item {
            Row(Modifier.fillMaxWidth()) {
                columns.forEach { Text(it, Modifier.width(cellWidth).padding(8.dp), style = MaterialTheme.typography.titleSmall, fontFamily = fontFamily) }
            }
            HorizontalDivider()
        }
        items(rows) { row ->
            Row {
                row.forEach { value ->
                    Text(
                        value?.toString() ?: stringResource(R.string.bot_data_null),
                        Modifier.width(cellWidth).padding(8.dp),
                        style = MaterialTheme.typography.bodySmall, fontFamily = fontFamily,
                    )
                }
            }
            HorizontalDivider()
        }
    }
}
