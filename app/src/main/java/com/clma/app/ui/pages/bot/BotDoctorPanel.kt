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
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotDoctorPanel(bot: Assistant, conversationId: String?) {
    if (!bot.isBot) return
    var screen by remember(bot.id) { mutableStateOf<DoctorScreen?>(null) }
    BotCollapsibleGroup(
        key = "doctor",
        title = stringResource(R.string.bot_doctor_title),
        initiallyExpanded = false,
    ) {
        BotButton(onClick = { screen = DoctorScreen.Workspace }) {
            MiuixText(stringResource(R.string.bot_doctor_workspace))
        }
        BotButton(onClick = { screen = DoctorScreen.Snapshots }) {
            MiuixText(stringResource(R.string.bot_doctor_snapshots))
        }
        BotButton(onClick = { screen = DoctorScreen.Runs }) {
            MiuixText(stringResource(R.string.bot_doctor_runs))
        }
    }

    when (screen) {
        DoctorScreen.Workspace -> WorkspaceDoctorDialog(bot) { screen = null }
        DoctorScreen.Snapshots -> BotDialog(
            onDismissRequest = { screen = null },
            title = stringResource(R.string.bot_doctor_snapshots),
            text = {
                MiuixSurface(Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
                    LocalSnapshotsTab(
                        onShowRestartDialog = { screen = DoctorScreen.Restart },
                        databaseOnly = true,
                    )
                }
            },
            confirmButton = {
                BotButton(onClick = { screen = null }) { MiuixText(stringResource(R.string.bot_doctor_close)) }
            },
        )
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

    BotDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = stringResource(R.string.bot_doctor_workspace),
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                MiuixText(stringResource(R.string.bot_doctor_isolation_scope))
                approval?.let { MiuixText(stringResource(R.string.bot_doctor_approval, it)) }
                if (busy) MiuixCircularProgressIndicator(Modifier.padding(vertical = 8.dp))
                report?.findings?.forEach { MiuixText(stringResource(it), Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            if (report?.canRepair == true) {
                BotButton(enabled = !busy, onClick = { scope.launch { inspect(repair = true) } }) {
                    MiuixText(stringResource(R.string.bot_doctor_repair))
                }
            } else if (report?.canProbe == true) {
                BotButton(enabled = !busy, onClick = { scope.launch { inspect(probe = true) } }) {
                    MiuixText(stringResource(R.string.bot_doctor_probe))
                }
            }
        },
        dismissButton = {
            BotButton(enabled = !busy, onClick = onDismiss) { MiuixText(stringResource(R.string.bot_doctor_close)) }
        },
    )
}
