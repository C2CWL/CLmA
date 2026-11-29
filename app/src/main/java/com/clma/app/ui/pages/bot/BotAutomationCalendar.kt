// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/RoutineCalendarPage.tsx, src/components/RoutinesPage.tsx, src/components/automations/AutomationsCalendar.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
// Adapted third-party code. See the repository’s third-party attribution for this file.
package com.clma.app.ui.pages.bot

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.botmode.botAssistants
import com.clma.app.data.botmode.calendarNextRun
import com.clma.app.data.botmode.calendarSlots
import com.clma.app.data.botmode.parseBotRoutineSchedule
import com.clma.app.data.botmode.routine.CheckBackOutcome
import com.clma.app.data.botmode.routine.CheckBackRun
import com.clma.app.data.botmode.routine.RoutineStore
import com.clma.app.data.botmode.routine.routineZone
import com.clma.app.data.datastore.Settings
import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.data.db.entity.ScheduledJobRunEntity
import com.clma.app.data.model.Assistant
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.repository.ScheduledJobRepository
import com.clma.app.data.repository.ScheduledJobRunRepository
import com.clma.app.ui.context.LocalNavController
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Users
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.Calendar03
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val RUN_LIMIT = 100

private data class AgendaEntry(
    val key: String,
    val at: Long,
    val assistantId: String,
    val jobId: String? = null,
    val conversationId: String? = null,
    val run: ScheduledJobRunEntity? = null,
    val note: String? = null,
    val quotaRetry: Boolean = false,
    val checkBackRun: CheckBackRun? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotAutomationCalendar(settings: Settings, modifier: Modifier = Modifier) {
    if (!settings.displaySetting.botModeEnabled) return
    val nav = LocalNavController.current
    val scope = rememberCoroutineScope()
    val conversationRepo = koinInject<ConversationRepository>()
    val jobsRepo = koinInject<ScheduledJobRepository>()
    val runsRepo = koinInject<ScheduledJobRunRepository>()
    val allJobs by remember(jobsRepo) { jobsRepo.observeAll() }.collectAsStateWithLifecycle(emptyList())
    val routineStore = koinInject<RoutineStore>()
    val snapshot by routineStore.snapshots.collectAsStateWithLifecycle()
    val checkBackReadFailed by produceState(false, routineStore) {
        try {
            routineStore.read()
        } catch (_: IOException) {
            value = true
        } catch (_: SerializationException) {
            value = true
        }
    }
    val nowMs by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(30_000)
        }
    }
    val bots = settings.botAssistants()
    var ownerFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = bots.firstOrNull { it.id.toString() == ownerFilter }
    val owners = (selected?.let { listOf(it) } ?: bots).associateBy { it.id.toString() }
    val jobs = allJobs.filter { it.assistantId in owners }.associateBy { it.id }
    var calendar by rememberSaveable { mutableStateOf(true) }
    var epochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    var detailsId by rememberSaveable { mutableStateOf<String?>(null) }

    val zone = routineZone(settings.customTimezone)
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val date = epochDay?.let(LocalDate::ofEpochDay) ?: today
    val fromMs = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val untilMs = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val ownerIds = owners.keys.toList()
    val runsFlow = remember(runsRepo, ownerIds, calendar, fromMs, untilMs) {
        runsRepo.observeBotRuns(
            ownerIds,
            if (calendar) fromMs else 0L,
            if (calendar) untilMs else Long.MAX_VALUE,
            RUN_LIMIT + 1,
        )
    }
    val loadedRuns by runsFlow.collectAsStateWithLifecycle(emptyList())
    val runs = loadedRuns.filter {
        it.jobId in jobs && (!calendar || (it.startedAtMs >= fromMs && it.startedAtMs < untilMs))
    }
    val routineHistory = runs.mapNotNull { run ->
        jobs[run.jobId]?.let { job ->
            AgendaEntry("run:${run.id}", run.startedAtMs, job.assistantId, job.id, run.conversationId, run)
        }
    }
    val checkBacks = snapshot.checkBacks.values.filter { it.assistantId in owners }.map {
        AgendaEntry("check:${it.id}", it.atMs, it.assistantId, conversationId = it.conversationId, note = it.note)
    }
    val checkBackHistory = snapshot.checkBackRuns.mapNotNull { run ->
        val item = run.checkBack
        if (item.assistantId !in owners || (calendar && run.finishedAtMs !in fromMs until untilMs)) {
            return@mapNotNull null
        }
        AgendaEntry(
            key = "check-run:${item.id}",
            at = run.finishedAtMs,
            assistantId = item.assistantId,
            conversationId = item.conversationId,
            note = item.note,
            checkBackRun = run,
        )
    }
    val recordedRuns = routineHistory + checkBackHistory
    val history = recordedRuns.sortedByDescending { it.at }.take(RUN_LIMIT)
    val forecast = produceState<List<AgendaEntry>?>(null, jobs, snapshot.routines, calendar, date, today, zone) {
        value = null
        value = if (calendar && date >= today) withContext(Dispatchers.Default) {
            jobs.values.flatMap { job ->
                val interval = snapshot.routines[job.id]?.options?.interval
                calendarSlots(job, fromMs, untilMs, zone, interval).map {
                    AgendaEntry("slot:${job.id}:$it", it, job.assistantId, job.id)
                }
            }
        } else emptyList()
    }.value
    val recordedSlots = routineHistory.take(RUN_LIMIT).mapNotNull { entry -> entry.run?.let { it.jobId to it.scheduledAtMs } }.toSet()
    val retries = jobs.values.mapNotNull { job ->
        val quota = snapshot.routines[job.id]?.quota?.takeIf { job.enabled } ?: return@mapNotNull null
        AgendaEntry("retry:${quota.runId}", quota.atMs, job.assistantId, job.id, quotaRetry = true)
    }
    val timeline = if (calendar) {
        (history + (checkBacks + retries).filter { it.at in fromMs until untilMs } + forecast.orEmpty().filter {
            it.jobId in jobs && it.at in fromMs until untilMs && (it.jobId to it.at) !in recordedSlots
        }).sortedBy { it.at }
    } else emptyList()
    val openConversation: (String, String, String?) -> Unit = { botId, id, jobId ->
        scope.launch {
            val parsed = runCatching { Uuid.parse(id) }.getOrNull() ?: return@launch
            if (conversationRepo.getAssistantIdOfConversation(parsed)?.toString() == botId) {
                nav.navigate(Screen.BotChat(botId, id))
            } else if (jobId != null) {
                detailsId = jobId
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "calendar-controls") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AutomationSegments(calendar) { calendar = it }
                BotInsetGroup {
                    BotCalendarFilter(bots, selected) { ownerFilter = it }
                    if (calendar) {
                        BotInsetDivider()
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { epochDay = date.minusDays(1).toEpochDay() }) {
                                Icon(HugeIcons.ArrowLeft01, stringResource(R.string.bot_calendar_previous),
                                    modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
                            }
                            TextButton(onClick = { choosingDate = true }, modifier = Modifier.weight(1f)) {
                                MiuixText(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                                    style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurface)
                            }
                            IconButton(onClick = { epochDay = date.plusDays(1).toEpochDay() }) {
                                Icon(Lucide.ChevronRight, stringResource(R.string.bot_calendar_next),
                                    modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (date != today) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                TextButton(onClick = { epochDay = null }) {
                                    MiuixText(stringResource(R.string.bot_calendar_today), color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
                if (checkBackReadFailed) {
                    MiuixText(stringResource(R.string.bot_calendar_check_error), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (calendar) {
            if (timeline.isEmpty() && forecast != null) {
                item { BotEmptyState(HugeIcons.Calendar03, stringResource(R.string.bot_calendar_empty_day)) }
            }
            items(timeline, key = { it.key }) { entry ->
                AgendaCard(entry, owners, jobs, zone, { detailsId = it }, openConversation)
            }
        } else {
            if (jobs.isEmpty() && checkBacks.isEmpty() && history.isEmpty()) {
                item { BotEmptyState(HugeIcons.Calendar03, stringResource(R.string.bot_calendar_empty)) }
            }
            val nextByJob = jobs.mapValues { (_, job) ->
                val retryAt = snapshot.routines[job.id]?.quota?.atMs?.takeIf { job.enabled }
                listOfNotNull(job.calendarNextRun(), retryAt).minOrNull()
            }
            val orderedJobs = jobs.values.sortedWith(compareBy({ nextByJob[it.id] ?: Long.MAX_VALUE }, { it.name }))
            if (orderedJobs.isNotEmpty()) {
                item { SmallTitle(stringResource(R.string.bot_routine_group_title)) }
            }
            items(orderedJobs, key = { "job:${it.id}" }) { job ->
                val state = when {
                    !job.enabled -> stringResource(R.string.bot_routine_paused)
                    nextByJob[job.id] != null ->
                        stringResource(R.string.bot_calendar_next_run, calendarDateTime(nextByJob.getValue(job.id)!!, zone))
                    job.scheduleType == "event" -> stringResource(R.string.bot_calendar_event)
                    else -> stringResource(R.string.bot_calendar_no_next)
                }
                CalendarCard(job.name, botName(owners[job.assistantId]), state, null) { detailsId = job.id }
            }
            items(checkBacks.sortedBy { it.at }, key = { it.key }) { entry ->
                AgendaCard(entry, owners, jobs, zone, { detailsId = it }, openConversation)
            }
            if (jobs.isNotEmpty() || checkBacks.isNotEmpty() || history.isNotEmpty()) {
                item { SmallTitle(stringResource(R.string.bot_calendar_runs)) }
                if (history.isEmpty()) {
                    item { BotEmptyState(HugeIcons.Calendar03, stringResource(R.string.bot_calendar_no_runs)) }
                }
            }
            items(history, key = { it.key }) { entry ->
                AgendaCard(entry, owners, jobs, zone, { detailsId = it }, openConversation)
            }
        }
        if (recordedRuns.size > RUN_LIMIT) {
            item { MiuixText(stringResource(R.string.bot_calendar_run_limit, RUN_LIMIT), Modifier.padding(12.dp)) }
        }
    }
    if (choosingDate && calendar) {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        BotDialog(
            onDismissRequest = { choosingDate = false },
            insideMargin = DpSize(0.dp, 16.dp),
            text = { DatePicker(picker) },
            confirmButton = {
                BotButton(
                    enabled = picker.selectedDateMillis != null,
                    onClick = {
                        picker.selectedDateMillis?.let {
                            epochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                        }
                        choosingDate = false
                    },
                ) { MiuixText(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                BotButton(onClick = { choosingDate = false }) { MiuixText(stringResource(android.R.string.cancel)) }
            },
        )
    }

    detailsId?.let(jobs::get)?.let { job ->
        val owner = owners[job.assistantId] ?: return@let
        val info: BotInfoVM = koinViewModel(key = "bot-calendar-${owner.id}", parameters = { parametersOf(owner.id.toString()) })
        BotDialog(
            onDismissRequest = { detailsId = null },
            title = job.name,
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiuixText(botName(owner))
                    if (job.scheduleType == "cron" || job.scheduleType == "once") {
                        MiuixText(botRoutineScheduleText(parseBotRoutineSchedule(job)))
                    }
                    BotButton(onClick = { info.setRoutineEnabled(job.id, !job.enabled) }) {
                        MiuixText(stringResource(if (job.enabled) R.string.bot_calendar_pause else R.string.bot_calendar_resume))
                    }
                }
            },
            confirmButton = {
                if (job.mode == "llm") {
                    BotButton(onClick = {
                        detailsId = null
                        nav.navigate(Screen.BotInfo(job.assistantId, routineId = job.id))
                    }) { MiuixText(stringResource(R.string.bot_routine_edit)) }
                }
            },
            dismissButton = {
                BotButton(onClick = { detailsId = null }) { MiuixText(stringResource(R.string.bot_calendar_close)) }
            },
        )
    }
}

@Composable
private fun AutomationSegments(calendar: Boolean, onSelect: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainerHigh)
            .selectableGroup().padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(R.string.bot_calendar_day, R.string.bot_calendar_overview).forEachIndexed { index, label ->
            val selected = calendar == (index == 0)
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (selected) colors.primaryContainer else Color.Transparent)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index == 0) })
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                MiuixText(stringResource(label), style = MaterialTheme.typography.labelLarge,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun BotCalendarFilter(bots: List<Assistant>, selected: Assistant?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val all = stringResource(R.string.bot_calendar_all_bots)
    Box {
        BotInsetRow(
            title = selected?.let { botName(it) } ?: all,
            icon = Lucide.Users,
            onClick = { expanded = true },
            trailing = { Icon(Lucide.ChevronDown, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        )
        BotMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            BotMenuItem(text = { MiuixText(all) }, onClick = { expanded = false; onSelect(null) })
            bots.forEach { bot ->
                BotMenuItem(text = { MiuixText(botName(bot)) }, onClick = { expanded = false; onSelect(bot.id.toString()) })
            }
        }
    }
}

@Composable
private fun AgendaCard(
    entry: AgendaEntry,
    owners: Map<String, Assistant>,
    jobs: Map<String, ScheduledJobEntity>,
    zone: ZoneId,
    openJob: (String) -> Unit,
    openChat: (String, String, String?) -> Unit,
) {
    val status = when {
        entry.checkBackRun != null -> stringResource(when (entry.checkBackRun.outcome) {
            CheckBackOutcome.REPLIED -> R.string.bot_calendar_completed
            CheckBackOutcome.NO_REPLY -> R.string.bot_check_back_no_result
            CheckBackOutcome.TIMED_OUT -> R.string.bot_calendar_timeout
        })
        entry.run != null -> stringResource(runStatus(entry.run))
        entry.quotaRetry -> stringResource(R.string.bot_calendar_retry)
        entry.note != null -> stringResource(R.string.bot_calendar_check_back)
        else -> stringResource(R.string.bot_calendar_scheduled)
    }
    val title = if (entry.checkBackRun != null) {
        stringResource(R.string.bot_calendar_check_back)
    } else {
        jobs[entry.jobId]?.name ?: status
    }
    CalendarCard(
        title = title,
        bot = botName(owners[entry.assistantId]),
        detail = stringResource(R.string.bot_calendar_entry, calendarDateTime(entry.at, zone), status),
        note = entry.note ?: entry.run?.errorMessage,
        result = entry.checkBackRun?.reply,
        onClick = {
            val chat = entry.conversationId
            if (chat != null) openChat(entry.assistantId, chat, entry.jobId)
            else entry.jobId?.let(openJob)
        },
    )
}

@Composable
private fun CalendarCard(
    title: String,
    bot: String,
    detail: String,
    note: String?,
    result: String? = null,
    onClick: () -> Unit,
) {
    MiuixCard(onClick = onClick, showIndication = true, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MiuixText(title, style = MiuixTheme.textStyles.headline2)
            MiuixText(bot, style = MiuixTheme.textStyles.footnote1)
            MiuixText(detail, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceSecondary)
            if (!note.isNullOrBlank()) MiuixText(note, style = MiuixTheme.textStyles.body2)
            if (!result.isNullOrBlank()) MiuixText(result, style = MiuixTheme.textStyles.body2)
        }
    }
}

@Composable
private fun botName(bot: Assistant?): String =
    bot?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.assistant_page_default_assistant)

@Composable
private fun calendarDateTime(at: Long, zone: ZoneId): String {
    val context = LocalContext.current
    val use24Hours = DateFormat.is24HourFormat(context)
    val locale = Locale.getDefault()
    val formatter = remember(use24Hours, locale) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (use24Hours) "MdHm" else "Mdhm"), locale)
    }
    return formatter.format(Instant.ofEpochMilli(at).atZone(zone))
}

private fun runStatus(run: ScheduledJobRunEntity): Int = when {
    run.outcome == "awaiting_approval" -> R.string.routine2_waiting_approval
    run.outcome == "waiting_quota" -> R.string.routine2_waiting_quota
    run.finishedAtMs == null -> R.string.bot_calendar_running
    else -> when (run.outcome) {
        "success" -> R.string.bot_calendar_completed
        "approval_expired", "cancelled" -> R.string.bot_calendar_cancelled
        "skipped", "skipped_catchup", "concurrent_skip" -> R.string.bot_calendar_skipped
        "timed_out" -> R.string.bot_calendar_timeout
        "process_killed_replay" -> R.string.bot_calendar_interrupted
        "failed" -> R.string.bot_calendar_failed
        else -> R.string.bot_calendar_other_result
    }
}
