package com.clma.app.ui.pages.setting.scheduledjobs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import com.clma.app.data.ai.scheduledJobModelLabel
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.context.LocalSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Also used by the scheduled-task tool card to show the existing runtime selection.
@Composable
internal fun scheduledJobModelText(modelId: String?): String = if (modelId == null) {
    stringResource(R.string.scheduled_job_model_default)
} else {
    LocalSettings.current.scheduledJobModelLabel(modelId)
        ?: stringResource(R.string.scheduled_job_model_unavailable)
}

@Composable
internal fun ScheduledJobSavingDialog(
    title: String,
    action: String,
    canSave: Boolean,
    save: suspend () -> Boolean,
    onDismiss: () -> Unit,
    content: @Composable (saving: Boolean) -> Unit,
) {
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AppAlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                content(saving)
                if (failed) Text(
                    stringResource(R.string.scheduled_job_save_failed),
                    color = MiuixTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            DialogPrimaryButton(enabled = canSave && !saving, onClick = {
                saving = true
                failed = false
                scope.launch {
                    try {
                        if (save()) onDismiss() else failed = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        saving = false
                    }
                }
            }) { Text(action) }
        },
        dismissButton = {
            DialogSecondaryButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
