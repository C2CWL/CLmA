// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/WorkspaceBackupRecovery.tsx, server/bot-box/self-check.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.clma.app.R
import com.clma.app.data.botmode.doctor.BotWorkspaceDoctor
import com.clma.app.data.botmode.doctor.WorkspaceDoctorReport
import com.clma.app.data.botmode.settings.BotApprovalLevel
import com.clma.app.data.botmode.settings.BotModeSettingsStore
import com.clma.app.data.botmode.settings.BotProfileStore
import com.clma.app.data.db.AppDatabase
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.isBot
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.app.ui.pages.backup.components.BackupDialog
import com.clma.app.ui.pages.backup.tabs.LocalSnapshotsTab
import com.clma.workspace.WorkspaceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun BotDoctorPanel(bot: Assistant, conversationId: String?) {
    if (!bot.isBot) return
    var screen by remember(bot.id) { mutableStateOf<DoctorScreen?>(null) }
    BotCollapsibleGroup(
        key = "doctor",
        title = stringResource(R.string.bot_doctor_title),
        initiallyExpanded = false,
    ) {
        TextButton(onClick = { screen = DoctorScreen.Workspace }) {
            Text(stringResource(R.string.bot_doctor_workspace))
        }
        TextButton(onClick = { screen = DoctorScreen.Snapshots }) {
            Text(stringResource(R.string.bot_doctor_snapshots))
        }
        TextButton(onClick = { screen = DoctorScreen.Runs }) {
            Text(stringResource(R.string.bot_doctor_runs))
        }
    }

    when (screen) {
        DoctorScreen.Workspace -> WorkspaceDoctorDialog(bot) { screen = null }
        DoctorScreen.Snapshots -> Dialog(onDismissRequest = { screen = null }) {
            Surface(shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
                    Text(
                        stringResource(R.string.bot_doctor_snapshots),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Surface(Modifier.weight(1f)) {
                        LocalSnapshotsTab(
                            onShowRestartDialog = { screen = DoctorScreen.Restart },
                            databaseOnly = true,
                        )
                    }
                    TextButton(onClick = { screen = null }) { Text(stringResource(R.string.bot_doctor_close)) }
                }
            }
        }
        DoctorScreen.Runs -> BotTraceDialog(bot.id.toString(), conversationId) { screen = null }
        DoctorScreen.Restart -> BackupDialog()
        null -> Unit
    }
}

private enum class DoctorScreen { Workspace, Snapshots, Runs, Restart }

@Composable
private fun WorkspaceDoctorDialog(bot: Assistant, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repository = koinInject<WorkspaceRepository>()
    val manager = koinInject<WorkspaceManager>()
    val database = koinInject<AppDatabase>()
    val defaults = koinInject<BotModeSettingsStore>()
    val profiles = koinInject<BotProfileStore>()
    val doctor = remember(context, repository, manager, database) {
        BotWorkspaceDoctor(context, repository, manager, database)
    }
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<WorkspaceDoctorReport?>(null) }
    var approval by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    suspend fun inspect(repair: Boolean = false, probe: Boolean = false) {
        busy = true
        try {
            val level = profiles.profile(bot.id.toString()).approvalLevel ?: defaults.settings.first().approvalLevel
            approval = context.getString(when (level) {
                BotApprovalLevel.ASK -> R.string.bot_doctor_approval_ask
                BotApprovalLevel.AUTO -> R.string.bot_doctor_approval_auto
                BotApprovalLevel.FULL -> R.string.bot_doctor_approval_full
            })
            report = doctor.inspect(bot, repair, probe)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            report = WorkspaceDoctorReport(listOf(R.string.bot_doctor_error))
        } finally {
            busy = false
        }
    }
    LaunchedEffect(bot.id, bot.workspaceId) { inspect() }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.bot_doctor_workspace)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.bot_doctor_isolation_scope))
                approval?.let { Text(stringResource(R.string.bot_doctor_approval, it)) }
                if (busy) CircularProgressIndicator(Modifier.padding(vertical = 8.dp))
                report?.findings?.forEach { Text(stringResource(it), Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            if (report?.canRepair == true) {
                TextButton(enabled = !busy, onClick = { scope.launch { inspect(repair = true) } }) {
                    Text(stringResource(R.string.bot_doctor_repair))
                }
            } else if (report?.canProbe == true) {
                TextButton(enabled = !busy, onClick = { scope.launch { inspect(probe = true) } }) {
                    Text(stringResource(R.string.bot_doctor_probe))
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.bot_doctor_close)) }
        },
    )
}
