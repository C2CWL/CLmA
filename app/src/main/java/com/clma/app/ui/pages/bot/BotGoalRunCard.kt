// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/GoalRunCard.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.botmode.goals.GOAL_MAX_TURNS
import com.clma.app.data.botmode.goals.GoalStatus
import com.clma.app.service.ChatService
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotGoalRunCard(
    key: String,
    goal: String,
    start: suspend (ChatService) -> Unit,
    modifier: Modifier = Modifier,
    canStart: Boolean = true,
    openTurn: ((Uuid, Uuid) -> Unit)? = null,
) {
    val service: ChatService = koinInject()
    val scope = rememberCoroutineScope()
    val record by remember(service, key) { service.observeBotGoalRun(key) }
        .collectAsStateWithLifecycle(initialValue = null)
    val run = record?.run
    if (record == null || goal.isBlank() && run == null) return
    var showDetails by remember(key) { mutableStateOf(false) }
    val status = run?.let {
        stringResource(when (it.status) {
            GoalStatus.WORKING -> R.string.bot_goal_run_working
            GoalStatus.COMPLETED -> R.string.bot_goal_run_completed
            GoalStatus.BLOCKED -> R.string.bot_goal_run_blocked
            GoalStatus.NEEDS_INPUT -> R.string.bot_goal_run_input
            GoalStatus.LIMIT -> R.string.bot_goal_run_limit
            GoalStatus.STOPPED -> R.string.bot_goal_run_stopped
            GoalStatus.INTERRUPTED -> R.string.bot_goal_run_interrupted
            GoalStatus.APPROVAL -> R.string.bot_goal_run_approval
            GoalStatus.UNAVAILABLE -> R.string.bot_goal_run_unavailable
            GoalStatus.TIMEOUT -> R.string.bot_goal_run_timeout
        })
    }
    val thread = run?.conversationId?.let(Uuid::parseOrNull)
    val bot = run?.turnBotId?.let(Uuid::parseOrNull)
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status ?: stringResource(R.string.bot_goal_conversation),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (run?.status == GoalStatus.WORKING) {
                    TextButton(onClick = { service.stopBotGoalRun(key) }) {
                        Text(stringResource(R.string.bot_goal_run_stop))
                    }
                } else if (goal.isNotBlank()) {
                    TextButton(enabled = canStart, onClick = { scope.launch { start(service) } }) {
                        Text(stringResource(R.string.bot_goal_run_start))
                    }
                }
            }
            Text(run?.goal ?: goal, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (run != null) {
                Text(
                    stringResource(R.string.bot_goal_run_turns, run.coordinatorName, run.turns, GOAL_MAX_TURNS),
                    style = MaterialTheme.typography.labelMedium,
                )
                if (run.detail.isNotBlank()) Text(
                    run.detail,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row {
                    TextButton(onClick = { showDetails = true }) {
                        Text(stringResource(R.string.bot_goal_run_details))
                    }
                    if (openTurn != null && thread != null && bot != null) {
                        TextButton(onClick = { openTurn(bot, thread) }) {
                            Text(stringResource(R.string.bot_goal_run_open))
                        }
                    }
                }
            }
        }
    }
    if (showDetails && run != null) {
        BotDialog(
            onDismissRequest = { showDetails = false },
            title = status.orEmpty(),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MiuixText(run.goal)
                    if (run.detail.isNotBlank()) MiuixText(run.detail, Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                BotButton(onClick = { showDetails = false }) { MiuixText(stringResource(R.string.bot_goal_run_close)) }
            },
        )
    }
}
