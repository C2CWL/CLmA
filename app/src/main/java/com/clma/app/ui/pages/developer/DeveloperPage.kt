package com.clma.app.ui.pages.developer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.ai.AILogging
import com.clma.app.data.ai.ContextSection
import com.clma.app.data.ai.ContextSectionKind
import com.clma.app.data.datastore.AiLogLevel
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsSegment
import com.clma.app.ui.theme.SettingsSegmentedRow
import com.clma.app.ui.theme.SettingsSwitch as Switch
import com.clma.app.ui.theme.SettingsTab
import com.clma.app.ui.theme.SettingsTabBar
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.common.android.Logging
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.FileScript
import org.koin.androidx.compose.koinViewModel

@Composable
fun DeveloperPage(vm: DeveloperVM = koinViewModel()) {
    val pages = rememberPagerState { 1 }
    val scope = rememberCoroutineScope()
    Scaffold(
        topBar = { SettingsTopBar(title = { Text(stringResource(R.string.ui_dev_page), maxLines = 1) }) },
        bottomBar = {
            DeveloperNavigation(pages.currentPage == 0) {
                scope.launch { pages.animateScrollToPage(0) }
            }
        },
    ) { padding ->
        HorizontalPager(state = pages, contentPadding = padding) { index ->
            if (index == 0) LoggingPaging(vm)
        }
    }
}

@Composable
private fun DeveloperNavigation(active: Boolean, open: () -> Unit) {
    SettingsTabBar {
        SettingsTab(
            selected = active,
            onClick = open,
            icon = { Icon(HugeIcons.FileScript, null) },
            label = { Text(stringResource(R.string.ui_dev)) },
        )
    }
}

private val inspectorGap = 8.dp

@Composable
fun LoggingPaging(vm: DeveloperVM) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(inspectorGap),
        contentPadding = PaddingValues(inspectorGap),
    ) {
        item { ContextInspectorPanel(vm) }
    }
}

@Composable
private fun InspectorCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SettingsDesign.card()),
        shape = SettingsDesign.CardShape,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(inspectorGap)) {
            content()
        }
    }
}

@Composable
fun ContextInspectorPanel(vm: DeveloperVM = koinViewModel()) {
    val logs by vm.logs.collectAsStateWithLifecycle()
    val level by vm.logLevel.collectAsStateWithLifecycle()
    val enabled by vm.contextInspectionEnabled.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(inspectorGap)) {
        InspectorCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.context_inspector_title), Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = vm::setContextInspectionEnabled)
            }
            InspectorNote(R.string.context_inspector_toggle_desc)
            InspectorNote(R.string.context_inspector_privacy)
            if (enabled) LevelSelector(level, vm::setLogLevel)
        }
        if (enabled) {
            val latest = logs.lastOrNull { it is AILogging.Generation } as? AILogging.Generation
            InspectionReport(latest, level)
        }
    }
}

@Composable
private fun InspectorNote(message: Int) {
    Text(
        stringResource(message),
        color = SettingsDesign.secondary(),
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun LevelSelector(current: AiLogLevel, select: (AiLogLevel) -> Unit) {
    Text(stringResource(R.string.context_inspector_log_level))
    SettingsSegmentedRow {
        for (option in AiLogLevel.entries) {
            SettingsSegment(selected = option == current, onClick = { select(option) }) {
                Text(option.name)
            }
        }
    }
}

@Composable
private fun InspectionReport(generation: AILogging.Generation?, level: AiLogLevel) {
    val expiry by Logging.fullContent.collectAsStateWithLifecycle()
    InspectorCard {
        Text(stringResource(R.string.context_inspector_title))
        Text(stringResource(R.string.context_inspector_scope))
        val previewsAllowed = expiry != null
        if (!previewsAllowed || level != AiLogLevel.DEBUG) {
            Text(stringResource(R.string.context_inspector_debug))
        }

        val snapshot = generation?.context
        if (snapshot == null) {
            Text(stringResource(R.string.context_inspector_empty))
            return@InspectorCard
        }

        val timestamp = DateFormat.getDateTimeInstance().format(Date(snapshot.capturedAt))
        Text("${generation?.modelId.orEmpty()} · $timestamp")
        Text(stringResource(R.string.context_inspector_size, snapshot.utf8Bytes))
        Text(stringResource(R.string.context_inspector_unknown_tokens))
        for (part in snapshot.sections) {
            SectionReport(part, snapshot.capturedAt, previewsAllowed)
        }
    }
}

private fun ContextSectionKind.titleResource(): Int = when (this) {
    ContextSectionKind.HISTORY -> R.string.context_inspector_history
    ContextSectionKind.MEMORY_SOURCE -> R.string.context_inspector_memory
    ContextSectionKind.SYSTEM -> R.string.context_inspector_system
    ContextSectionKind.TOOLS -> R.string.context_inspector_tools
    ContextSectionKind.SYNTHETIC -> R.string.context_inspector_synthetic
}

@Composable
private fun SectionReport(part: ContextSection, capturedAt: Long, previewsAllowed: Boolean) {
    Text(stringResource(part.kind.titleResource()))
    Text(stringResource(R.string.context_inspector_section_size, part.chars, part.utf8Bytes))
    if (!previewsAllowed) return
    val content = part.preview ?: return
    var showing by remember(capturedAt, part.kind) { mutableStateOf(false) }
    TextButton(onClick = { showing = !showing }) {
        val action = if (showing) R.string.context_inspector_hide else R.string.context_inspector_show
        Text(stringResource(action))
    }
    if (showing) SelectionContainer { Text(content) }
    if (part.truncated) Text(stringResource(R.string.context_inspector_truncated))
}
