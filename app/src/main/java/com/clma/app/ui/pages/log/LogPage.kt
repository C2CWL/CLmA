package com.clma.app.ui.pages.log

import android.content.ClipData
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.TextField
import androidx.compose.ui.Alignment
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.settingsFieldColors
import com.clma.app.ui.theme.SettingsScrollingTabs
import com.clma.app.ui.theme.SettingsScrollingTab
import com.clma.app.ui.pages.setting.settingsPageContainerColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.ai.provider.providers.openai.PromptCacheDiagnostics
import com.clma.app.R
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.ui.JsonTree
import com.clma.app.ui.hooks.rememberTextFileExport
import com.clma.app.ui.pages.developer.ContextInspectorPanel
import com.clma.app.ui.theme.JetbrainsMono
import com.clma.app.utils.JsonInstantPretty
import com.clma.common.android.LogCategory
import com.clma.common.android.LogEntry
import com.clma.common.android.LogFilter
import com.clma.common.android.LogLevel
import com.clma.common.android.Logging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Download01
import org.koin.compose.koinInject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.uuid.Uuid

private val LogCategory.labelResource: Int
    get() = when (this) {
        LogCategory.HTTP -> R.string.log_page_category_http
        LogCategory.GENERATION -> R.string.log_page_category_generation
        LogCategory.TOOL -> R.string.log_page_category_tool
        LogCategory.COMPRESSION -> R.string.log_page_category_compression
        LogCategory.MASKING -> R.string.log_page_category_masking
        LogCategory.AUTH -> R.string.log_page_category_auth
        LogCategory.MCP -> R.string.log_page_category_mcp
        LogCategory.ERROR -> R.string.log_page_category_error
        LogCategory.SYSTEM -> R.string.log_page_category_system
    }

@Composable
fun LogPage() {
    var logs by remember { mutableStateOf(Logging.getRecentLogs()) }
    // Live: Logging.version is bumped on every new entry and on clear. StateFlow conflates,
    // so the delay below caps re-reads at ~5/s during log bursts (e.g. streaming) while the
    // last change is never missed.
    LaunchedEffect(Unit) {
        Logging.version.collect {
            logs = Logging.getRecentLogs()
            delay(200)
        }
    }
    // Lines left on disk by earlier app sessions. Read once off the main thread (the files
    // can be a few MB); re-read after Clear via clearCount.
    var clearCount by remember { mutableIntStateOf(0) }
    var earlierLogs by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(clearCount) {
        earlierLogs = withContext(Dispatchers.IO) { Logging.readEarlierSessionLogs() }
    }
    val settingsStore = koinInject<SettingsStore>()
    val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf(LogFilter()) }
    val exportFilter = filter
    val exportLogs = rememberTextFileExport(
        "CLmA-logs",
        writeZip = { Logging.writeLogZip(it, "CLmA-logs.txt", exportFilter) },
    )

    Scaffold(
        topBar = {
            SettingsTopBar(
                title = { Text(stringResource(R.string.setting_page_request_logs)) },
                navigationIcon = { BackButton() },
                actions = {
                    IconButton(
                        onClick = exportLogs,
                    ) {
                        Icon(
                            HugeIcons.Download01,
                            contentDescription = stringResource(R.string.log_page_export_zip),
                        )
                    }
                    IconButton(
                        onClick = {
                            Logging.clear()
                            logs = Logging.getRecentLogs()
                            earlierLogs = emptyList()
                            clearCount++
                        }
                    ) {
                        Icon(HugeIcons.Delete01, stringResource(R.string.log_page_clear_logs))
                    }
                },


            )
        },

        containerColor = settingsPageContainerColor(),
    ) { contentPadding ->
        UnifiedLogList(
            logs = logs,
            filter = filter,
            onFilterChange = { filter = it },
            earlierLogs = earlierLogs,
            requestLoggingEnabled = settings.recordRequests,
            promptCacheDiagnosticsEnabled = settings.promptCacheDiagnostics,
            onRequestLoggingChange = { enabled ->
                // Apply right away; the persisted value is what survives a restart.
                Logging.setRequestLoggingEnabled(enabled)
                scope.launch {
                    settingsStore.update { it.copy(recordRequests = enabled) }
                }
            },
            onPromptCacheDiagnosticsChange = { enabled ->
                PromptCacheDiagnostics.setEnabled(enabled)
                scope.launch {
                    settingsStore.update { it.copy(promptCacheDiagnostics = enabled) }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        )
    }
}

@Composable
private fun UnifiedLogList(
    logs: List<LogEntry>,
    filter: LogFilter,
    onFilterChange: (LogFilter) -> Unit,
    earlierLogs: List<String>,
    requestLoggingEnabled: Boolean,
    onRequestLoggingChange: (Boolean) -> Unit,
    promptCacheDiagnosticsEnabled: Boolean,
    onPromptCacheDiagnosticsChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedLogId by remember { mutableStateOf<Uuid?>(null) }
    val fullContentExpiry by Logging.fullContent.collectAsStateWithLifecycle()
    var remainingSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(fullContentExpiry) {
        while (true) {
            remainingSeconds = (Logging.remainingFullContentMs() + 999) / 1000
            if (remainingSeconds == 0L) break
            delay(1000)
        }
    }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    val filteredLogs = remember(logs, filter) { logs.filter(filter::matches).sortedByDescending { it.timestamp } }
    var earlierExpanded by remember { mutableStateOf(false) }
    val visibleEarlierLogs = remember(earlierLogs, filter) { earlierLogs.filter(filter::matches) }

    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(16.dp),
    ) {

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = SettingsDesign.CardShape,
                colors = CardDefaults.cardColors(containerColor = SettingsDesign.card()),
            ) {
                LoggingSwitchRow(
                    title = stringResource(R.string.log_page_record_requests),
                    description = stringResource(R.string.log_page_record_requests_desc),
                    enabled = requestLoggingEnabled,
                    onEnabledChange = onRequestLoggingChange,
                )
                HorizontalDivider(color = SettingsDesign.divider(), modifier = Modifier.padding(horizontal = SettingsDesign.RowInset))
                LoggingSwitchRow(
                    title = stringResource(R.string.log_page_prompt_cache_diagnostics),
                    description = stringResource(R.string.log_page_prompt_cache_diagnostics_desc),
                    enabled = promptCacheDiagnosticsEnabled,
                    onEnabledChange = onPromptCacheDiagnosticsChange,
                )
                HorizontalDivider(color = SettingsDesign.divider(), modifier = Modifier.padding(horizontal = SettingsDesign.RowInset))
                val warning = stringResource(R.string.log_page_full_content_desc)
                val countdown = stringResource(
                    R.string.log_page_full_content_remaining, remainingSeconds / 60, remainingSeconds % 60,
                )
                LoggingSwitchRow(
                    title = stringResource(R.string.log_page_full_content),
                    description = if (fullContentExpiry != null) "$warning\n$countdown" else warning,
                    enabled = fullContentExpiry != null,
                    onEnabledChange = Logging::setFullContentEnabled,
                )
            }
        }

        item { ContextInspectorPanel() }

        item {
            TextField(
                value = filter.query,
                onValueChange = { onFilterChange(filter.copy(query = it)) },
                placeholder = { Text(stringResource(R.string.log_page_search)) },
                singleLine = true,
                shape = SettingsDesign.SearchShape,
                colors = settingsFieldColors(search = true),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            SettingsScrollingTabs {
                SettingsScrollingTab(
                    selected = filter.category == null,
                    onClick = { onFilterChange(filter.copy(category = null)) },
                ) { Text(stringResource(R.string.log_page_all_categories)) }
                LogCategory.entries.forEach { category ->
                    SettingsScrollingTab(
                        selected = filter.category == category,
                        onClick = { onFilterChange(filter.copy(category = category)) },
                    ) { Text(stringResource(category.labelResource)) }
                }
            }
        }
        if (filteredLogs.isEmpty() && visibleEarlierLogs.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.log_page_no_matching_entries),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = SettingsDesign.secondary(),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        items(filteredLogs, key = { it.id }, contentType = { it.javaClass.simpleName }) { log ->
            when (log) {
                is LogEntry.RequestLog -> RequestLogCard(
                    log = log,
                    onClick = {
                        selectedLogId = log.id
                        scope.launch { sheetState.show() }
                    }
                )

                is LogEntry.TextLog -> TextLogCard(log = log)
            }
        }

        if (visibleEarlierLogs.isNotEmpty()) {
            item(key = "earlier_logs_header", contentType = "earlier_logs_header") {
                EarlierLogsHeader(
                    lineCount = visibleEarlierLogs.size,
                    expanded = earlierExpanded || filter.query.isNotBlank(),
                    onToggle = { earlierExpanded = !earlierExpanded }
                )
            }
            if (earlierExpanded || filter.query.isNotBlank()) {
                // One lazy item per line, so only what is on screen gets composed.
                itemsIndexed(
                    visibleEarlierLogs,
                    key = { index, _ -> "earlier_log_$index" },
                    contentType = { _, _ -> "earlier_log_line" }
                ) { _, line ->
                    EarlierLogLine(line)
                }
            }
        }
    }

    logs.filterIsInstance<LogEntry.RequestLog>().firstOrNull { it.id == selectedLogId }?.let { log ->
        ModalBottomSheet(
            onDismissRequest = { selectedLogId = null },
            sheetState = sheetState,
            containerColor = settingsPageContainerColor(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = SettingsDesign.CardRadius, topEnd = SettingsDesign.CardRadius),
        ) {
            RequestLogDetail(if (fullContentExpiry == null) log.copy(requestBody = null) else log)
        }
    }
}

@Composable
private fun LoggingSwitchRow(
    title: String,
    description: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SettingsDesign.RowInset, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = SettingsDesign.primary(), style = MaterialTheme.typography.titleSmall)
            Text(description, color = SettingsDesign.secondary(), style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = enabled, onCheckedChange = onEnabledChange)
    }
}

@Composable
private fun RequestLogCard(log: LogEntry.RequestLog, onClick: () -> Unit) {
    val dateFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = SettingsDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = SettingsDesign.card()),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = log.method,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = dateFormat.format(Date(log.timestamp)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = log.url,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = JetbrainsMono,
                maxLines = 2
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                log.responseCode?.let { code ->
                    Text(
                        text = stringResource(R.string.log_page_status_value, code),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (code in 200..299) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )
                }
                log.durationMs?.let { duration ->
                    Text(
                        text = "${duration}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            log.error?.let { error ->
                Text(
                    text = stringResource(R.string.log_page_error_value, error),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun RequestLogDetail(log: LogEntry.RequestLog) {
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    SelectionContainer {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.log_page_request_details),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = SettingsDesign.CardShape,
                    colors = CardDefaults.cardColors(containerColor = SettingsDesign.card()),
                ) {
                    Column(Modifier.padding(SettingsDesign.RowInset), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DetailSection(stringResource(R.string.log_page_detail_time), dateFormat.format(Date(log.timestamp)))
                        DetailSection("URL", log.url)
                        DetailSection(stringResource(R.string.log_page_detail_method), log.method)
                        log.responseCode?.let { DetailSection(stringResource(R.string.log_page_detail_status), it.toString()) }
                        log.durationMs?.let { DetailSection(stringResource(R.string.log_page_detail_duration), "${it} ms") }
                        log.error?.let { DetailSection(stringResource(R.string.log_page_detail_error), it) }
                    }
                }
            }

            if (log.requestHeaders.isNotEmpty()) {
                item {
                    HorizontalDivider(color = SettingsDesign.divider())
                    Text(
                        text = stringResource(R.string.log_page_request_headers),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                log.requestHeaders.forEach { (key, value) ->
                    item {
                        HeaderItem(key, value)
                    }
                }
            }

            item {
                DetailSection(stringResource(R.string.log_page_correlation), correlationText(log))
            }
            log.requestBytes?.let { bytes ->
                item {
                    Text(stringResource(R.string.log_page_request_bytes, bytes))
                }
            }
            log.requestBody?.let { body ->
                item {
                    HorizontalDivider(color = SettingsDesign.divider())
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.log_page_request_body),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        IconButton(
                            onClick = {
                                scope.launch {
                                    clipboard.setClipEntry(
                                        ClipEntry(ClipData.newPlainText("Request Body", body))
                                    )
                                }
                            }
                        ) {
                            Icon(
                                imageVector = HugeIcons.Copy01,
                                contentDescription = stringResource(R.string.copy)
                            )
                        }
                    }
                    val jsonElement = remember(body) {
                        runCatching { JsonInstantPretty.parseToJsonElement(body) }.getOrNull()
                    }
                    if (jsonElement != null) {
                        JsonTree(
                            json = jsonElement,
                            modifier = Modifier.padding(top = 4.dp),
                            initialExpandLevel = 2
                        )
                    } else {
                        Text(
                            text = body,
                            fontFamily = JetbrainsMono,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            log.responseBody?.let { body ->
                item {
                    HorizontalDivider(color = SettingsDesign.divider())
                    SelectionContainer {
                        DetailSection(stringResource(R.string.log_page_response_preview), body)
                    }
                }
            }

            if (log.responseHeaders.isNotEmpty()) {
                item {
                    HorizontalDivider(color = SettingsDesign.divider())
                    Text(
                        text = stringResource(R.string.log_page_response_headers),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                log.responseHeaders.forEach { (key, value) ->
                    item {
                        HeaderItem(key, value)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailSection(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = JetbrainsMono
        )
    }
}

@Composable
private fun HeaderItem(key: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = key,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = JetbrainsMono
        )
    }
}

@Composable
private fun TextLogCard(log: LogEntry.TextLog) {
    val dateFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    // Only warnings and errors get colour; everything else stays quiet so the eye lands on
    // what actually went wrong.
    val levelColor = when (log.level) {
        LogLevel.ERROR -> MaterialTheme.colorScheme.error
        LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = SettingsDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = SettingsDesign.card()),
    ) {
        SelectionContainer {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = log.level.name,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = levelColor
                        )
                        Text(
                            text = log.tag,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = dateFormat.format(Date(log.timestamp)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = correlationText(log),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetbrainsMono,
                )
                Text(
                    text = log.message,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetbrainsMono
                )
            }
        }
    }
}

private fun correlationText(log: LogEntry): String =
    "session_id=${log.correlation.sessionId}\nrequest_id=${log.correlation.requestId}"

@Composable
private fun EarlierLogsHeader(
    lineCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = SettingsDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = SettingsDesign.card()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.log_page_earlier_logs),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.log_page_earlier_logs_desc, lineCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = if (expanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                contentDescription = null
            )
        }
    }
}

@Composable
private fun EarlierLogLine(line: String) {
    // Plain monospace text: these lines are already formatted (and redacted) on disk.
    SelectionContainer {
        Text(
            text = line,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = JetbrainsMono,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        )
    }
}
