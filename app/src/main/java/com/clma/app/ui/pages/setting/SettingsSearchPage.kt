package com.clma.app.ui.pages.setting

import com.clma.app.data.assistant.isInActiveLibrary
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import com.clma.app.data.files.SkillManager
import com.clma.app.data.files.SkillMetadata
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.app.ui.theme.SettingsChrome
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.context.LocalNavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.util.Locale

private const val MAX_RESULTS = 200

@Composable
fun SettingsSearchPage(vm: SettingVM = koinViewModel()) {
    SettingsChrome {
        val nav = LocalNavController.current
        val context = LocalContext.current
        val settings by vm.settings.collectAsStateWithLifecycle()
        val color = settingsPageContainerColor()
        val heading = stringResource(R.string.settings_search_page_title)
        val focus = remember { FocusRequester() }
        var input by rememberSaveable { mutableStateOf("") }
        var focusedOnce by rememberSaveable { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            if (focusedOnce) return@LaunchedEffect
            focusedOnce = true
            focus.requestFocus()
        }

        val results = searchResults(context, settings, input)
        MiuixScaffold(
            containerColor = color,
            topBar = {
                SettingsTopBar(
                    title = { Text(heading) },
                    navigationIcon = { SettingsBackButton() },
                )
            },
        ) { insets ->
            Column(Modifier.fillMaxSize().padding(insets)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    shape = SettingsDesign.SearchShape,
                    placeholder = { Text(stringResource(R.string.settings_search_placeholder)) },
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = SettingsDesign.PageInset, vertical = 6.dp)
                        .focusRequester(focus),
                )
                Box(Modifier.weight(1f)) {
                    ResultList(results) { row ->
                        nav.navigate(row.route) { launchSingleTop = true }
                    }
                }
            }
        }
    }
}

@Composable
private fun searchResults(context: Context, settings: Settings, input: String): List<SettingsSearchItem> {
    val repository = koinInject<WorkspaceRepository>()
    val manager = koinInject<SkillManager>()
    val flow = remember(repository) { repository.listFlow() }
    val workspaces by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    val skills by produceState(emptyList<SkillMetadata>(), manager) {
        value = withContext(Dispatchers.IO) {
            runCatching { manager.listSkills() }.getOrElse { emptyList() }
        }
    }

    val localized = remember(context) { context.stringLookup() }
    val fallback = remember(context) {
        val english = Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) }
        context.createConfigurationContext(english).stringLookup()
    }
    val index = remember(settings.developerMode) {
        settingsSearchIndex(developerMode = settings.developerMode)
    }
    val extra = remember(index, settings, workspaces, skills) {
        val content = with(settings) {
            SettingsSearchUserContent(
                workspaces = workspaces.map { SettingsSearchUserItem(it.id, it.name, it.root) },
                skills = skills.map { SettingsSearchUserItem(it.name, it.name, it.description) },
                quickMessages = quickMessages.map { SettingsSearchUserItem(it.id.toString(), it.title, it.content) },
                modeInjections = modeInjections.map { SettingsSearchUserItem(it.id.toString(), it.name) },
                lorebooks = lorebooks.map { SettingsSearchUserItem(it.id.toString(), it.name, it.description) },
                mcpServers = mcpServers.map { SettingsSearchUserItem(it.id.toString(), it.commonOptions.name) },
                providers = providers.map { SettingsSearchUserItem(it.id.toString(), it.name) },
                searchServices = searchServices.map { SettingsSearchUserItem(it.id.toString(), it.displayName) },
                assistants = assistants.filter { settings.isInActiveLibrary(it.id) }
                    .map { SettingsSearchUserItem(it.id.toString(), it.name) },
                ttsProviders = ttsProviders.map { SettingsSearchUserItem(it.id.toString(), it.name) },
                asrProviders = asrProviders.map { SettingsSearchUserItem(it.id.toString(), it.name) },
            )
        }
        settingsSearchDynamicEntries(content, index)
    }
    return remember(index, extra, input) {
        val term = input.trim()
        when {
            term.isEmpty() -> index.filter { it.parentTitleRes == null }
            else -> rankSettingsSearch(term, index + extra, localized, fallback).take(MAX_RESULTS)
        }
    }
}

private fun Context.stringLookup(): (Int) -> String {
    val strings = mutableMapOf<Int, String>()
    return { resource -> strings.getOrPut(resource) { getString(resource) } }
}

@Composable
private fun ResultList(rows: List<SettingsSearchItem>, open: (SettingsSearchItem) -> Unit) {
    if (rows.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.settings_search_no_results),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = SettingsDesign.PageInset, vertical = 8.dp),
    ) {
        item {
            CardGroup {
                for (row in rows) {
                    item(
                        onClick = { open(row) },
                        overlineContent = { ResultPath(row) },
                        headlineContent = { Text(row.displayTitle()) },
                        supportingContent = row.supportingText(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultPath(row: SettingsSearchItem) {
    val labels = (listOf(row.groupRes) + row.breadcrumbRes).map { stringResource(it) }
    Text(labels.joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SettingsSearchItem.displayTitle(): String = when (this) {
    is SettingsSearchEntry -> stringResource(titleRes)
    is SettingsSearchDynamicEntry -> if (titleRes == 0) title else stringResource(titleRes)
}

private fun SettingsSearchItem.supportingText(): (@Composable () -> Unit)? {
    when (this) {
        is SettingsSearchEntry -> {
            val description = descriptionRes ?: return null
            return { Text(stringResource(description)) }
        }
        is SettingsSearchDynamicEntry -> {
            val detail = subtitle ?: return null
            return { Text(detail, overflow = TextOverflow.Ellipsis, maxLines = 2) }
        }
    }
}
