package com.clma.app.ui.pages.setting.scheduledjobs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.clma.app.ui.theme.SettingsTopBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.data.db.entity.ScheduledJobRunEntity
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.theme.CustomColors
import com.clma.app.ui.theme.SettingsDesign
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.clma.app.utils.base64Encode
import com.clma.app.utils.formatRelativeAgo
import com.clma.app.utils.plus
import org.koin.androidx.compose.koinViewModel

@Composable
fun ScheduledJobDetailScreen(
    jobId: String,
    vm: ScheduledJobsViewModel = koinViewModel(),
) {
    val nav = LocalNavController.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var job by remember(jobId) { mutableStateOf<ScheduledJobEntity?>(null) }
    var loaded by remember(jobId) { mutableStateOf(false) }
    var history by remember(jobId) { mutableStateOf<List<ScheduledJobRunEntity>>(emptyList()) }
    var showDeleteConfirm by remember(jobId) { mutableStateOf(false) }
    var launching by remember(jobId) { mutableStateOf(false) }
    var showModel by remember(jobId) { mutableStateOf(false) }

    LaunchedEffect(jobId) {
        job = vm.get(jobId)
        history = vm.history(jobId)
        loaded = true
    }

    val current = job
    if (current == null) {
        Scaffold(
            topBar = {
                SettingsTopBar(
                    title = { Text(stringResource(R.string.setting_page_scheduled_jobs)) },
                    navigationIcon = { BackButton() },

                )
            },
            containerColor = CustomColors.topBarColors.containerColor,
        ) { padding ->
            Column(modifier = Modifier.padding(padding).fillMaxSize()) {
                if (loaded) Text(
                    text = stringResource(R.string.scheduled_job_ui_missing),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    if (showModel) {
        ScheduledJobReplaceModelDialog(
            current = current.modelId,
            save = { id ->
                if (vm.replaceModel(current.id, id)) {
                    job = vm.get(current.id)
                    true
                } else false
            },
            onDismiss = { showModel = false },
        )
    }

    if (showDeleteConfirm) {
        AppAlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.setting_page_scheduled_jobs_delete_confirm_title)) },
            text = { Text(stringResource(R.string.setting_page_scheduled_jobs_delete_confirm_body)) },
            confirmButton = {
                DialogPrimaryButton(destructive = true, onClick = {
                    showDeleteConfirm = false
                    vm.delete(current.id) { nav.popBackStack() }
                }) {
                    Text(
                        stringResource(R.string.setting_page_scheduled_jobs_delete_confirm_yes),
                    )
                }
            },
            dismissButton = {
                DialogSecondaryButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.setting_page_scheduled_jobs_delete_confirm_no))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            SettingsTopBar(
                title = { Text(current.name) },
                navigationIcon = { BackButton() },


            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().background(SettingsDesign.card()).navigationBarsPadding()) {
                com.clma.app.ui.theme.SettingsDivider()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    DialogPrimaryButton(modifier = Modifier.weight(1f), enabled = !launching, onClick = {
                        launching = true
                        scope.launch {
                            try {
                                val outcome = vm.runNow(current.id)
                                history = vm.history(current.id)
                                job = vm.get(current.id)
                                val msgRes = when (outcome) {
                                    ScheduledJobsViewModel.RunNowOutcome.Fired ->
                                        R.string.setting_page_scheduled_jobs_run_now_fired
                                    ScheduledJobsViewModel.RunNowOutcome.Disabled ->
                                        R.string.setting_page_scheduled_jobs_run_now_disabled
                                    ScheduledJobsViewModel.RunNowOutcome.NotFound ->
                                        R.string.setting_page_scheduled_jobs_run_now_not_found
                                }
                                launching = false
                                snackbarHostState.showSnackbar(ctx.getString(msgRes))
                            } finally {
                                launching = false
                            }
                        }
                    }) {
                        Text(stringResource(R.string.setting_page_scheduled_jobs_run_now), textAlign = TextAlign.Center)
                    }
                    DialogSecondaryButton(modifier = Modifier.weight(1f), onClick = {
                        nav.navigate(
                            Screen.Chat(
                                id = kotlin.uuid.Uuid.random().toString(),
                                text = ctx.getString(R.string.setting_page_scheduled_jobs_edit_prefill, current.name).base64Encode(),
                            )
                        )
                    }) {
                        Text(stringResource(R.string.setting_page_scheduled_jobs_edit), textAlign = TextAlign.Center)
                    }
                    TextButton(onClick = { showDeleteConfirm = true }) {
                        Text(stringResource(R.string.setting_page_scheduled_jobs_delete), color = MiuixTheme.colorScheme.error)
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },

        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = innerPadding + PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (current.mode == "llm") {
                item("model") {
                    ScheduledJobModelEntry(current.modelId) { showModel = true }
                }
            }
            item("schedule") {
                JobDetailCard(stringResource(R.string.setting_page_scheduled_jobs_section_schedule)) {
                    val active = current.enabled
                    val ended = !active && current.scheduleType == "once" && current.lastRunAtMs != null
                    JobStatus(stringResource(when {
                        active -> R.string.scheduled_job_ui_active
                        ended -> R.string.scheduled_job_ui_ended
                        else -> R.string.scheduled_job_ui_paused
                    }), accent = active)
                    MiuixText(summariseSchedule(current), style = MiuixTheme.textStyles.headline2,
                        color = SettingsDesign.primary())
                    current.timezone?.takeIf(String::isNotBlank)?.let {
                        Metadata(stringResource(R.string.setting_page_scheduled_jobs_schedule_tz, it))
                    }
                    current.startAtUnixMs?.let {
                        Metadata(stringResource(R.string.setting_page_scheduled_jobs_schedule_starts, formatAbsoluteForDetail(it, current.timezone)))
                    }
                    current.endAtUnixMs?.let {
                        Metadata(stringResource(R.string.setting_page_scheduled_jobs_schedule_ends, formatAbsoluteForDetail(it, current.timezone)))
                    }
                }
            }
            current.description?.takeIf(String::isNotBlank)?.let { description ->
                item("description") {
                    JobDetailCard(stringResource(R.string.setting_page_scheduled_jobs_section_description)) { MiuixText(description, color = SettingsDesign.primary()) }
                }
            }
            item("payload") {
                JobDetailCard(stringResource(R.string.setting_page_scheduled_jobs_section_what_runs)) {
                    JobStatus(modeLabel(current))
                    if (current.mode == "llm") {
                        current.prompt?.takeIf(String::isNotBlank)?.let {
                            MiuixText(it, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(MiuixTheme.colorScheme.surfaceVariant).padding(12.dp),
                                style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurface)
                        }
                    } else {
                        val actions = remember(current.actionsJson) { parseActions(current.actionsJson) }
                        if (actions.isEmpty()) Metadata(stringResource(R.string.setting_page_scheduled_jobs_no_actions))
                        else actions.forEachIndexed { idx, action -> ActionRow(idx + 1, action) }
                    }
                }
            }
            item("stats") {
                JobDetailCard(stringResource(R.string.setting_page_scheduled_jobs_section_stats)) { StatsBlock(current) }
            }
            item("history-title") {
                if (history.isEmpty()) {
                    JobDetailCard(stringResource(R.string.setting_page_scheduled_jobs_section_history)) {
                        Metadata(stringResource(R.string.setting_page_scheduled_jobs_history_empty))
                    }
                } else {
                    SectionHeader(stringResource(R.string.setting_page_scheduled_jobs_section_history), Modifier.padding(horizontal = 5.dp))
                }
            }
            items(history, key = { "history:${it.id}" }) { run ->
                JobDetailCard {
                    val outcome = when (run.outcome) {
                        "success" -> if (run.finishedAtMs == null) R.string.scheduled_job_ui_run_running else R.string.scheduled_job_ui_run_success
                        "failed" -> R.string.scheduled_job_ui_run_failed
                        "timed_out" -> R.string.scheduled_job_ui_run_timeout
                        "skipped_catchup", "concurrent_skip" -> R.string.scheduled_job_ui_run_skipped
                        "process_killed_replay" -> R.string.scheduled_job_ui_run_replayed
                        else -> R.string.scheduled_job_ui_run_unknown
                    }
                    JobStatus(stringResource(outcome), accent = run.outcome == "success",
                        danger = run.outcome == "failed" || run.outcome == "timed_out")
                    Metadata(formatAbsoluteForDetail(run.startedAtMs, current.timezone))
                    run.errorMessage?.takeIf(String::isNotBlank)?.let { Metadata(it.take(60)) }
                }
            }
        }
    }
}

@Composable
private fun JobDetailCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(SettingsDesign.CardShape).background(SettingsDesign.card()).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) SectionHeader(title)
        content()
    }
}

@Composable
private fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    MiuixText(text, style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
        color = SettingsDesign.secondary(), modifier = modifier.semantics { heading() })
}

@Composable
private fun Metadata(text: String) {
    MiuixText(text, style = MiuixTheme.textStyles.footnote1, color = SettingsDesign.secondary())
}

@Composable
private fun JobStatus(text: String, accent: Boolean = false, danger: Boolean = false) {
    val colors = MiuixTheme.colorScheme
    val ink = when {
        danger -> colors.error
        accent -> colors.primary
        else -> SettingsDesign.secondary()
    }
    MiuixText(text, color = ink, style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.background(ink.copy(alpha = .14f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp))
}

private data class ParsedAction(val tool: String, val argsBlock: String)

/**
 * Parse the actions JSON the LLM stored. We don't ship the LLM's WorkflowAction model
 * here — the cron-jobs side stores raw JSON — so we render it best-effort: tool name on
 * the header line, args dump in a "show args" expand.
 */
private fun parseActions(actionsJson: String?): List<ParsedAction> {
    if (actionsJson.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = Json.parseToJsonElement(actionsJson) as? JsonArray ?: return emptyList()
        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val tool = obj["tool"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val args = obj["args"]?.toString().orEmpty()
            ParsedAction(tool, args)
        }
    }.getOrDefault(emptyList())
}

@Composable
private fun ActionRow(index: Int, action: ParsedAction) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MiuixTheme.colorScheme.surfaceVariant,
                RoundedCornerShape(10.dp),
            )
            .padding(8.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("$index. ", style = MaterialTheme.typography.bodyMedium,
                color = MiuixTheme.colorScheme.onSurface)
            Text(
                action.tool,
                color = MiuixTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            )
        }
        if (action.argsBlock.isNotBlank() && action.argsBlock != "{}") {
            val expandActionLabel = if (expanded) stringResource(R.string.code_block_collapse) else stringResource(R.string.code_block_expand)
            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                modifier = Modifier.semantics {
                    contentDescription = "$index. ${action.tool} ($expandActionLabel)"
                }
            ) {
                Text(
                    if (expanded) stringResource(R.string.setting_page_scheduled_jobs_hide_args)
                    else stringResource(R.string.setting_page_scheduled_jobs_show_args),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (expanded) {
                Text(
                    action.argsBlock,
                    color = MiuixTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun StatsBlock(job: ScheduledJobEntity) {
    val rel = relativeStrings()
    val nowMs by rememberTickingNowMs()
    val next = job.nextRunAtMs?.let { formatAbsoluteForDetail(it, job.timezone) }
        ?: stringResource(R.string.scheduled_job_ui_unscheduled)
    val previous = job.lastRunAtMs?.let { formatRelativeAgo(it, nowMs, rel) }
        ?: stringResource(R.string.scheduled_job_ui_never)
    val runs = job.maxRuns?.let { "${job.runsSoFar} / $it" } ?: job.runsSoFar.toString()
    StatsValue(stringResource(R.string.scheduled_job_ui_next), next, emphasized = true)
    StatsValue(stringResource(R.string.scheduled_job_ui_previous), previous)
    StatsValue(stringResource(R.string.scheduled_job_ui_runs), runs)
    if (job.scheduleType == "cron") {
        Metadata(stringResource(R.string.setting_page_scheduled_jobs_stat_catchup, job.catchup))
    }
}

@Composable
private fun StatsValue(label: String, value: String, emphasized: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 42.dp).background(
            MiuixTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp)
        ).padding(horizontal = 11.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Metadata(label)
        MiuixText(value, style = MiuixTheme.textStyles.body2,
            color = if (emphasized) MiuixTheme.colorScheme.primary else SettingsDesign.primary())
    }
}
