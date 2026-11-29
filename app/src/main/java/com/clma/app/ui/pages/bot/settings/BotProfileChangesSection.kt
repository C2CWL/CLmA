// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/bot-settings/HistorySection.tsx, src/components/bot-settings/ProposalStatus.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.botmode.settings.BotProfileStore
import com.clma.app.data.botmode.settings.ProfileAction
import com.clma.app.data.botmode.settings.ProfileChange
import com.clma.app.data.botmode.settings.ProfileChangeKind
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.bot.BotDialog
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotProfileChangesSection(botId: String) {
    val store: BotProfileStore = koinInject()
    val state by remember(store, botId) { store.observeChanges(botId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val changes = state ?: return
    val scope = rememberCoroutineScope()
    var selected by remember(botId) { mutableStateOf<String?>(null) }
    var history by remember(botId) { mutableStateOf(false) }
    var error by remember(botId) { mutableStateOf(false) }
    var busy by remember(botId) { mutableStateOf(false) }

    for (proposal in changes.proposals) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.bot_profile_proposal)) },
            supportingContent = { Text(proposal.reason, maxLines = 2) },
            modifier = Modifier.clickable {
                error = false
                selected = proposal.id
            },
        )
    }
    TextButton(onClick = { history = true }) { Text(stringResource(R.string.bot_profile_history)) }

    val proposal = changes.proposals.find { it.id == selected }
    val entry = proposal ?: changes.history.find { it.id == selected }
    if (entry != null) {
        val stale = proposal != null && proposal.baseVersion != changes.version
        val canUndo = proposal == null && changes.history.firstOrNull()?.id == entry.id &&
            entry.kind == ProfileChangeKind.APPROVED
        fun resolve(action: ProfileAction) {
            if (busy) return
            busy = true
            scope.launch {
                try {
                    if (store.resolve(botId, entry.id, action)) selected = null else error = true
                } catch (_: IOException) {
                    error = true
                } finally {
                    busy = false
                }
            }
        }
        BotDialog(
            onDismissRequest = { if (!busy) selected = null },
            title = stringResource(if (proposal != null) R.string.bot_profile_proposal else R.string.bot_profile_history),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (entry.reason.isNotBlank()) MiuixText(entry.reason)
                    ProfileFieldDiff(R.string.bot_profile_description, entry.before.description, entry.after.description)
                    ProfileFieldDiff(R.string.bot_profile_soul, entry.before.soul, entry.after.soul)
                    if (stale || error) MiuixText(
                        stringResource(if (stale) R.string.bot_profile_stale else R.string.bot_profile_save_failed),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            confirmButton = {
                when {
                    proposal != null -> BotButton(enabled = !stale && !busy, onClick = { resolve(ProfileAction.APPROVE) }) {
                        MiuixText(stringResource(R.string.bot_profile_approve))
                    }
                    canUndo -> BotButton(enabled = !busy, onClick = { resolve(ProfileAction.UNDO) }) {
                        MiuixText(stringResource(R.string.bot_profile_undo))
                    }
                    else -> BotButton(onClick = { selected = null }) {
                        MiuixText(stringResource(R.string.bot_goal_run_close))
                    }
                }
            },
            dismissButton = {
                if (proposal != null) {
                    BotButton(enabled = !busy, onClick = { resolve(ProfileAction.DISMISS) }) {
                        MiuixText(stringResource(R.string.bot_profile_dismiss))
                    }
                } else if (canUndo) {
                    BotButton(enabled = !busy, onClick = { selected = null }) {
                        MiuixText(stringResource(R.string.bot_goal_run_close))
                    }
                }
            },
        )
    } else if (history) {
        BotDialog(
            onDismissRequest = { history = false },
            title = stringResource(R.string.bot_profile_history),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (changes.history.isEmpty()) MiuixText(stringResource(R.string.bot_profile_history_empty))
                    changes.history.forEach { change ->
                        ListItem(
                            headlineContent = { MiuixText(stringResource(change.label())) },
                            supportingContent = { MiuixText(remember(change.timeMs) {
                                DateFormat.getDateTimeInstance().format(Date(change.timeMs))
                            }) },
                            modifier = Modifier.clickable {
                                error = false
                                selected = change.id
                            },
                        )
                    }
                }
            },
            confirmButton = {
                BotButton(onClick = { history = false }) { MiuixText(stringResource(R.string.bot_goal_run_close)) }
            },
        )
    }
}

private fun ProfileChange.label(): Int = when (kind) {
    ProfileChangeKind.MANUAL -> R.string.bot_profile_manual_version
    ProfileChangeKind.APPROVED -> R.string.bot_profile_approved_version
    ProfileChangeKind.UNDO -> R.string.bot_profile_undo_version
}

@Composable
private fun ProfileFieldDiff(label: Int, before: String, after: String) {
    if (before == after) return
    MiuixText(stringResource(label), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
    MiuixText(stringResource(R.string.bot_profile_before), style = MaterialTheme.typography.labelMedium)
    MiuixText(before.ifEmpty { stringResource(R.string.bot_info_not_set) })
    MiuixText(
        stringResource(R.string.bot_profile_after),
        Modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.labelMedium,
    )
    MiuixText(after.ifEmpty { stringResource(R.string.bot_info_not_set) })
}
