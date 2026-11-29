// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/HandoffCard.tsx, src/components/HandoffStatusChip.tsx, src/components/PeerExchange.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.chat.botmode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.botmode.BotTurnFollowup
import com.clma.app.data.botmode.PeerHandoff
import com.clma.app.data.botmode.PeerStatus
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.isBot
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.bot.BotDialog
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotHandoffDetails(
    handoffs: List<PeerHandoff>,
    conversationId: Uuid,
    assistants: List<Assistant>,
    canOpen: suspend (Uuid, Uuid) -> Boolean,
    onOpen: (Uuid, Uuid) -> Unit,
) {
    if (handoffs.isEmpty()) return
    var expanded by remember(conversationId) { mutableStateOf(false) }
    val needsUser = handoffs.any { it.task.detail == BotTurnFollowup.NEEDS_USER }
    TextButton(onClick = { expanded = true }) {
        Text(stringResource(if (needsUser) R.string.bot_handoff_attention else R.string.bot_handoff_title))
    }
    if (!expanded) return

    val scope = rememberCoroutineScope()
    val bots = remember(assistants) { assistants.filter { it.isBot }.associateBy { it.id.toString() } }
    BotDialog(
        onDismissRequest = { expanded = false },
        title = stringResource(R.string.bot_handoff_title),
        confirmButton = {
            BotButton(onClick = { expanded = false }) { MiuixText(stringResource(R.string.bot_handoff_close)) }
        },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(handoffs, key = { it.task.id }) { handoff ->
                    val task = handoff.task
                    val recipient = bots[task.botId]?.name?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.bot_handoff_bot_unavailable)
                    val relatedIsRecipient = handoff.thread.conversationId != conversationId.toString()
                    val relatedBot = bots[if (relatedIsRecipient) task.botId else task.sourceBot]
                    val relatedChat = Uuid.parseOrNull(if (relatedIsRecipient) handoff.thread.conversationId else task.requester)
                    var unavailable by remember { mutableStateOf(false) }
                    var opening by remember { mutableStateOf(false) }
                    MiuixCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiuixText(
                                stringResource(
                                    when (task.delivery) {
                                        BotTurnFollowup.REVIEW -> R.string.bot_handoff_review_recipient
                                        BotTurnFollowup.INCIDENT -> R.string.bot_handoff_supervisor_recipient
                                        BotTurnFollowup.RECOVERY -> R.string.bot_handoff_recovery_recipient
                                        else -> R.string.bot_handoff_recipient
                                    },
                                    recipient,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            MiuixText(stringResource(handoffStatus(task.status, task.detail, task.delivery, task.result)))
                            if (task.result.isNotBlank()) {
                                SelectionContainer { MiuixText(task.result) }
                            }
                            if (relatedBot != null && relatedChat != null && !unavailable) {
                                BotButton(enabled = !opening, onClick = {
                                    opening = true
                                    scope.launch {
                                        try {
                                            if (canOpen(relatedChat, relatedBot.id)) {
                                                expanded = false
                                                onOpen(relatedBot.id, relatedChat)
                                            } else unavailable = true
                                        } finally {
                                            opening = false
                                        }
                                    }
                                }) {
                                    MiuixText(stringResource(R.string.bot_handoff_open))
                                }
                            } else {
                                MiuixText(stringResource(R.string.bot_handoff_conversation_unavailable))
                            }
                        }
                    }
                }
            }
        },
    )
}

private fun handoffStatus(status: PeerStatus, detail: String, delivery: String, result: String): Int {
    if (detail == BotTurnFollowup.NEEDS_USER) return R.string.bot_handoff_needs_user
    if (delivery == BotTurnFollowup.REVIEW && status == PeerStatus.COMPLETED) {
        return when (BotTurnFollowup.verdict(result)) {
            BotTurnFollowup.Verdict.PASS -> R.string.bot_review_passed
            BotTurnFollowup.Verdict.ISSUES -> R.string.bot_review_issues
            BotTurnFollowup.Verdict.UNCHECKED -> R.string.bot_review_unchecked
        }
    }
    return when (status) {
        PeerStatus.QUEUED -> R.string.bot_handoff_queued
        PeerStatus.RUNNING -> R.string.bot_handoff_running
        PeerStatus.COMPLETED -> R.string.bot_handoff_completed
        PeerStatus.FAILED -> R.string.bot_handoff_failed
        PeerStatus.CANCELLED -> R.string.bot_handoff_cancelled
        PeerStatus.TIMED_OUT -> R.string.bot_handoff_timed_out
    }
}
