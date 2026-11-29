// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/inbox/InboxPanel.tsx, src/components/inbox/InboxAnswer.tsx, src/components/SidebarThreadRow.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.botmode.BotConfirmedChatTools
import com.clma.app.data.botmode.inbox.BotInboxState
import com.clma.app.data.botmode.inbox.BotInboxStore
import com.clma.app.data.botmode.inbox.InboxSnooze
import com.clma.app.data.botmode.inbox.InboxThread
import com.clma.app.data.botmode.inbox.PersonFollowUp
import com.clma.app.data.botmode.inbox.observeInboxThreads
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.service.ChatService
import com.clma.app.service.PendingToolInteractions
import com.clma.app.ui.components.message.BotConfirmedToolCard
import com.clma.app.ui.components.message.InteractiveToolCard
import com.clma.app.ui.components.message.ToolApprovalForm
import com.clma.app.ui.components.miuix.MiuixPageScaffold
import com.clma.app.ui.context.LocalNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import org.koin.compose.koinInject
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.SnackbarHost as MiuixSnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState as MiuixSnackbarHostState
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class InboxTab(val label: Int) {
    ATTENTION(R.string.bot_inbox_attention),
    APPROVALS(R.string.bot_inbox_approvals),
    QUESTIONS(R.string.bot_inbox_questions),
    RUNNING(R.string.bot_inbox_running),
    FINISHED(R.string.bot_inbox_finished),
    FOLLOW_UPS(R.string.bot_inbox_follow_ups),
    SNOOZED(R.string.bot_inbox_snoozed),
}

@Composable
internal fun BotInboxPage(bots: Map<Uuid, String>) {
    val nav = LocalNavController.current
    val chatService: ChatService = koinInject()
    val repository: ConversationRepository = koinInject()
    val context = LocalContext.current
    val store = remember(context) { BotInboxStore(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { MiuixSnackbarHostState() }
    val saveError = stringResource(R.string.bot_settings_save_failed)
    val botIds = bots.keys
    var loadFailed by remember { mutableStateOf(false) }
    val threadFlow = remember(botIds, repository, chatService) {
        val flows = botIds.map { observeInboxThreads(it, repository, chatService) }
        val combined = if (flows.isEmpty()) flowOf(emptyList())
        else combine(flows) { lists -> lists.flatMap { it }.sortedByDescending { it.updatedAt } }
        combined.catch {
            if (it !is IOException) throw it
            loadFailed = true
        }
    }
    val threads by threadFlow.collectAsStateWithLifecycle(initialValue = null)
    val inboxFlow = remember(store) {
        store.state.catch {
            if (it !is IOException) throw it
            loadFailed = true
        }
    }
    val inbox by inboxFlow.collectAsStateWithLifecycle(initialValue = null)
    val now by produceState(System.currentTimeMillis(), inbox?.snoozes) {
        while (true) {
            val current = System.currentTimeMillis()
            value = current
            val next = inbox?.snoozes?.values?.mapNotNull { it.untilMs }?.filter { it > current }?.minOrNull()
            delay((next?.minus(current) ?: 60_000L).coerceIn(1L, 60_000L))
        }
    }

    var tab by rememberSaveable { mutableStateOf(InboxTab.ATTENTION) }
    MiuixPageScaffold(
        title = stringResource(R.string.bot_inbox_title),
        navigationIcon = {
            MiuixIconButton(onClick = { nav.popBackStack() }) {
                MiuixIcon(HugeIcons.ArrowLeft01, contentDescription = stringResource(R.string.back))
            }
        },
        snackbarHost = { MiuixSnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InboxTab.entries.forEach { item ->
                    BotFilterButton(selected = tab == item, onClick = { tab = item }, label = { MiuixText(stringResource(item.label)) })
                }
            }
            val current = inbox
            val saved = threads
            if (loadFailed) {
                MiuixText(stringResource(R.string.bot_inbox_load_error), Modifier.padding(20.dp))
                return@Column
            }
            if (current == null || saved == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { MiuixCircularProgressIndicator() }
                return@Column
            }
            val cards = saved.mapNotNull { thread ->
                if (thread.assistantId !in bots) return@mapNotNull null
                val id = thread.id.toString()
                val botId = thread.assistantId.toString()
                val snooze = current.snoozes[id]?.takeIf { it.assistantId == botId && it.isActive(now, thread.activity) }
                val followUp = current.followUps[id]?.takeIf {
                    it.assistantId == botId && it.isWaiting(thread.lastUserMessage)
                }
                val pending = when (tab) {
                    InboxTab.ATTENTION -> thread.pending
                    InboxTab.APPROVALS -> thread.pending.filterNot(PendingToolInteractions::needsInput)
                    InboxTab.QUESTIONS -> thread.pending.filter(PendingToolInteractions::needsInput)
                    else -> emptyList()
                }
                val show = when (tab) {
                    InboxTab.SNOOZED -> snooze != null
                    else -> snooze == null && when (tab) {
                        InboxTab.ATTENTION, InboxTab.APPROVALS, InboxTab.QUESTIONS -> pending.isNotEmpty()
                        InboxTab.RUNNING -> thread.running
                        InboxTab.FINISHED -> !thread.running && thread.pending.isEmpty() && followUp == null
                        InboxTab.FOLLOW_UPS -> followUp != null
                        InboxTab.SNOOZED -> false
                    }
                }
                if (show) InboxCardItem(thread, snooze, followUp, pending) else null
            }
            if (cards.isEmpty()) {
                MiuixText(stringResource(R.string.bot_inbox_empty), Modifier.padding(20.dp))
            }
            key(tab) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(cards, key = { it.thread.id.toString() }) { item ->
                        val thread = item.thread
                        val id = thread.id.toString()
                        val open = { nav.navigate(Screen.BotChat(thread.assistantId.toString(), id)) }
                        fun edit(transform: (BotInboxState) -> BotInboxState) {
                            scope.launch {
                                try {
                                    store.update(transform)
                                } catch (_: IOException) {
                                    snackbar.showSnackbar(saveError)
                                }
                            }
                        }
                        InboxCard(
                            item = item,
                            botName = bots.getValue(thread.assistantId),
                            service = chatService,
                            onOpen = open,
                            onSnooze = { until ->
                                val value = InboxSnooze(thread.assistantId.toString(), until, thread.activity)
                                edit { it.copy(snoozes = it.snoozes + (id to value)) }
                            },
                            onWake = { edit { it.copy(snoozes = it.snoozes - id) } },
                            onResolve = {
                                edit {
                                    if (it.followUps[id]?.id == item.followUp?.id) {
                                        it.copy(followUps = it.followUps - id)
                                    } else it
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private data class InboxCardItem(
    val thread: InboxThread,
    val snooze: InboxSnooze?,
    val followUp: PersonFollowUp?,
    val pending: List<com.clma.ai.ui.UIMessagePart.Tool>,
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun InboxCard(
    item: InboxCardItem,
    botName: String,
    service: ChatService,
    onOpen: () -> Unit,
    onSnooze: (Long?) -> Unit,
    onWake: () -> Unit,
    onResolve: () -> Unit,
) {
    val thread = item.thread
    MiuixCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MiuixText(thread.title.ifBlank { botName }, style = MiuixTheme.textStyles.headline2)
            if (thread.title.isNotBlank()) MiuixText(botName, style = MiuixTheme.textStyles.footnote1)
            item.snooze?.let {
                MiuixText(it.untilMs?.let(::inboxTime) ?: stringResource(R.string.bot_inbox_until_activity))
            }
            item.followUp?.let {
                MiuixText(stringResource(R.string.bot_inbox_waiting_detail, it.person, it.subject))
                MiuixText(if (it.reminded) stringResource(R.string.bot_inbox_checked)
                    else stringResource(R.string.bot_inbox_check_at, inboxTime(it.dueAt)))
            }
            item.pending.forEach { tool ->
                key(tool.toolCallId) {
                    val approve: (String, Boolean, String, ChatService.ApprovalScope, String) -> Unit =
                        { callId, approved, reason, scope, name ->
                            service.handleToolApproval(
                                thread.id, callId, approved, reason, scope = scope, toolName = name,
                                inboxAssistantId = thread.assistantId,
                            )
                        }
                    if (BotConfirmedChatTools.contains(tool.toolName)) {
                        BotConfirmedToolCard(
                            tool = tool,
                            conversationId = thread.id,
                            loading = false,
                            onDecision = { accepted ->
                                approve(
                                    tool.toolCallId, accepted, "",
                                    ChatService.ApprovalScope.Once, tool.toolName,
                                )
                            },
                        )
                    } else if (PendingToolInteractions.needsInput(tool)) {
                        InteractiveToolCard(
                            tool = tool,
                            onToolApproval = approve,
                            onToolAnswer = { callId, answer ->
                                service.handleToolApproval(
                                    thread.id, callId, approved = true, answer = answer,
                                    inboxAssistantId = thread.assistantId,
                                )
                            },
                        )
                    } else {
                        ToolApprovalForm(tool, approve, botLabels = true)
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BotButton(onClick = onOpen) { MiuixText(stringResource(R.string.bot_inbox_open_chat)) }
                if (item.snooze == null) SnoozeMenu(onSnooze)
                else BotButton(onClick = onWake) { MiuixText(stringResource(R.string.bot_inbox_wake)) }
                if (item.followUp != null) {
                    BotButton(onClick = onResolve) { MiuixText(stringResource(R.string.bot_inbox_resolve)) }
                }
            }
        }
    }
}

@Composable
private fun SnoozeMenu(onSnooze: (Long?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Box {
        BotButton(onClick = { expanded = true }) { MiuixText(stringResource(R.string.bot_inbox_snooze)) }
        BotMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            BotMenuItem(
                text = { MiuixText(stringResource(R.string.bot_inbox_until_activity)) },
                onClick = {
                    expanded = false
                    onSnooze(null)
                },
            )
            BotMenuItem(
                text = { MiuixText(stringResource(R.string.bot_inbox_choose_time)) },
                onClick = {
                    expanded = false
                    val default = LocalDateTime.now().plusHours(1)
                    DatePickerDialog(context, { _, year, month, day ->
                        TimePickerDialog(context, { _, hour, minute ->
                            val time = LocalDateTime.of(year, month + 1, day, hour, minute)
                                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            if (time > System.currentTimeMillis()) onSnooze(time)
                            else android.widget.Toast.makeText(context, R.string.bot_inbox_future_time, android.widget.Toast.LENGTH_SHORT).show()
                        }, default.hour, default.minute, android.text.format.DateFormat.is24HourFormat(context)).show()
                    }, default.year, default.monthValue - 1, default.dayOfMonth).apply {
                        datePicker.minDate = System.currentTimeMillis()
                    }.show()
                },
            )
        }
    }
}

private fun inboxTime(at: Long): String = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(at))
