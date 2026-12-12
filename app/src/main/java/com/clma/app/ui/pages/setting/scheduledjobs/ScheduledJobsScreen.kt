package com.clma.app.ui.pages.setting.scheduledjobs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import com.clma.app.ui.context.LocalSettings
import com.clma.app.data.assistant.activeLibraryIsBot
import com.clma.app.ui.theme.SettingsTopBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.ui.components.ScheduledTaskReliabilityCard
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.theme.CustomColors
import com.clma.app.utils.RelativeTimeStrings
import com.clma.app.utils.formatRelativeAgo
import com.clma.app.utils.plus
import org.koin.androidx.compose.koinViewModel

@Composable
fun ScheduledJobsScreen(vm: ScheduledJobsViewModel = koinViewModel()) {
    val nav = LocalNavController.current
    val jobs by vm.jobs.collectAsStateWithLifecycle()
    var showHowItWorks by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var pendingDelete by remember { mutableStateOf<Set<String>?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteFailed by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val failureText = stringResource(R.string.scheduled_job_bulk_delete_failed)
    val visibleIds = remember(jobs) { jobs.mapTo(mutableSetOf()) { it.id } }
    val selected = selectedScheduledJobIds(selection, visibleIds)
    val allSelected = visibleIds.isNotEmpty() && selected.size == visibleIds.size

    fun leaveSelection() {
        selecting = false
        selection = emptySet()
    }

    BackHandler(enabled = selecting) { if (!deleting) leaveSelection() }
    LaunchedEffect(visibleIds) {
        selection = selectedScheduledJobIds(selection, visibleIds)
    }
    LaunchedEffect(deleteFailed) {
        if (deleteFailed) {
            snackbar.showSnackbar(failureText)
            deleteFailed = false
        }
    }

    pendingDelete?.let { snapshot ->
        val confirmed = selectedScheduledJobIds(snapshot, visibleIds)
        AppAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.scheduled_job_bulk_delete_title, confirmed.size)) },
            text = { Text(stringResource(R.string.scheduled_job_bulk_delete_body)) },
            confirmButton = {
                DialogPrimaryButton(destructive = true, enabled = confirmed.isNotEmpty(), onClick = {
                    pendingDelete = null
                    deleting = true
                    vm.deleteSelected(confirmed) { failed ->
                        deleting = false
                        if (failed.isEmpty()) leaveSelection()
                        else {
                            selection = failed
                            deleteFailed = true
                        }
                    }
                }) { Text(stringResource(R.string.setting_page_scheduled_jobs_delete_confirm_yes)) }
            },
            dismissButton = {
                DialogSecondaryButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    val settings = LocalSettings.current
    if (showCreate) {
        ScheduledJobCreateDialog(vm, onDismiss = { showCreate = false })
    }

    if (showHowItWorks) {
        AppAlertDialog(
            onDismissRequest = { showHowItWorks = false },
            title = { Text(stringResource(R.string.setting_page_scheduled_jobs_how_it_works_title)) },
            text = { Text(stringResource(R.string.setting_page_scheduled_jobs_how_it_works_body)) },
            confirmButton = {
                DialogPrimaryButton(onClick = { showHowItWorks = false }) {
                    Text(stringResource(R.string.setting_page_scheduled_jobs_how_it_works_dismiss))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            SettingsTopBar(
                title = {
                    Text(
                        if (selecting) stringResource(R.string.scheduled_job_selection_count, selected.size)
                        else stringResource(R.string.setting_page_scheduled_jobs),
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    if (selecting) {
                        TextButton(onClick = { leaveSelection() }, enabled = !deleting) {
                            Text(stringResource(R.string.cancel))
                        }
                    } else BackButton()
                },
                actions = {
                    if (selecting) {
                        TextButton(
                            onClick = { selection = if (allSelected) emptySet() else visibleIds },
                            enabled = visibleIds.isNotEmpty() && !deleting,
                        ) {
                            Text(stringResource(if (allSelected) R.string.scheduled_job_clear_selection
                                else R.string.scheduled_job_select_all))
                        }
                        TextButton(
                            onClick = { pendingDelete = selected },
                            enabled = selected.isNotEmpty() && !deleting,
                        ) {
                            val color = if (selected.isNotEmpty() && !deleting) MaterialTheme.colorScheme.error
                                else Color.Unspecified
                            Text(stringResource(R.string.setting_page_scheduled_jobs_delete), color = color)
                        }
                    } else {
                        if (jobs.isNotEmpty()) {
                            TextButton(onClick = { selecting = true }) {
                                Text(stringResource(R.string.scheduled_job_select))
                            }
                        }
                        TextButton(
                            onClick = { showCreate = true },
                            enabled = !settings.activeLibraryIsBot() && settings.scheduledJobAssistant() != null,
                        ) { Text(stringResource(R.string.scheduled_job_create)) }
                    }
                },
            )
        },

        containerColor = CustomColors.topBarColors.containerColor,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { innerPadding ->
        if (jobs.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 8.dp)) {
                ScheduledTaskReliabilityCard()
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.setting_page_scheduled_jobs_empty),
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = innerPadding + PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item { ScheduledTaskReliabilityCard() }
                items(jobs, key = { it.id }) { job ->
                    ScheduledJobRow(
                        job = job,
                        selecting = selecting,
                        selected = job.id in selected,
                        selectionEnabled = !deleting,
                        onSelection = {
                            selection = toggleScheduledJobSelection(selectedScheduledJobIds(selection, visibleIds), job.id)
                        },
                        onToggle = { enabled -> vm.setEnabled(job.id, enabled) },
                        onOpen = { nav.navigate(Screen.ScheduledJobDetail(job.id)) },
                        onStartSelection = {
                            selection = setOf(job.id)
                            selecting = true
                        },
                    )
                }
                item {
                    TextButton(
                        onClick = { showHowItWorks = true },
                        modifier = Modifier.padding(8.dp),
                    ) {
                        Text(stringResource(R.string.setting_page_scheduled_jobs_how_it_works))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduledJobRow(
    job: ScheduledJobEntity,
    selecting: Boolean,
    selected: Boolean,
    selectionEnabled: Boolean,
    onSelection: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onStartSelection: () -> Unit,
) {
    val rel = relativeStrings()
    val nowMs by rememberTickingNowMs()
    val schedule = summariseSchedule(job)
    val statusLine: String = when (job.lastRunAtMs) {
        null -> stringResource(R.string.setting_page_scheduled_jobs_subtitle_never_run)
        else -> {
            val ago = formatRelativeAgo(job.lastRunAtMs, nowMs, rel)
            stringResource(R.string.setting_page_scheduled_jobs_subtitle_ran, ago)
        }
    }
    val interaction = if (selecting) {
        Modifier.toggleable(
            value = selected, enabled = selectionEnabled, role = Role.Checkbox,
            onValueChange = { onSelection() },
        )
    } else {
        Modifier.combinedClickable(
            onClickLabel = stringResource(R.string.edit),
            onLongClickLabel = stringResource(R.string.scheduled_job_select),
            onLongClick = onStartSelection,
            onClick = onOpen,
        )
    }
    ListItem(
        modifier = Modifier.fillMaxWidth().then(interaction).padding(horizontal = 8.dp),
        headlineContent = { Text(job.name) },
        supportingContent = {
            Text(
                text = "${stringResource(R.string.setting_page_scheduled_jobs_subtitle_when, schedule)}\n$statusLine",
                maxLines = 3,
                style = MaterialTheme.typography.bodySmall,
            )
        },
        trailingContent = {
            if (selecting) {
                Checkbox(checked = selected, onCheckedChange = null, enabled = selectionEnabled)
            } else {
                Switch(
                    checked = job.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.semantics { contentDescription = job.name },
                )
            }
        },
    )
    HorizontalDivider()
}

@Composable
internal fun relativeStrings(): RelativeTimeStrings = RelativeTimeStrings(
    justNow = stringResource(R.string.relative_time_just_now),
    secondsAgo = stringResource(R.string.relative_time_seconds_ago),
    minutesAgo = stringResource(R.string.relative_time_minutes_ago),
    hoursAgo = stringResource(R.string.relative_time_hours_ago),
    daysAgo = stringResource(R.string.relative_time_days_ago),
)

@Composable
internal fun rememberTickingNowMs(): State<Long> {
    val state = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            state.longValue = System.currentTimeMillis()
            delay(30_000L)
        }
    }
    return state
}
