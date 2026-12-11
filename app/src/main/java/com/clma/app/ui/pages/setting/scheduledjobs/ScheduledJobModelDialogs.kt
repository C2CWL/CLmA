package com.clma.app.ui.pages.setting.scheduledjobs

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.ai.provider.ModelType
import com.clma.app.R
import com.clma.app.data.ai.scheduledJobModel
import com.clma.app.data.ai.scheduledJobModelLabel
import com.clma.app.data.ai.scheduledJobModelProviders
import com.clma.app.ui.components.ai.ModelListSheet
import com.clma.app.ui.components.ai.rememberModelListState
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.theme.SettingsSwitch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.uuid.Uuid

@Composable
internal fun scheduledJobModelText(modelId: String?): String = if (modelId == null) {
    stringResource(R.string.scheduled_job_model_default)
} else {
    LocalSettings.current.scheduledJobModelLabel(modelId)
        ?: stringResource(R.string.scheduled_job_model_unavailable)
}

@Composable
private fun ScheduledJobModelField(modelId: String?, enabled: Boolean, onChange: (String?) -> Unit) {
    val settings = LocalSettings.current
    val providers = remember(settings.providers) { settings.scheduledJobModelProviders() }
    val picker = rememberModelListState(
        modelId = modelId?.let { Uuid.parseOrNull(it) },
        providers = providers,
        type = ModelType.CHAT,
    )
    Text(stringResource(R.string.scheduled_job_model_value, scheduledJobModelText(modelId)))
    Row {
        TextButton(onClick = picker::open, enabled = enabled && providers.isNotEmpty()) {
            Text(stringResource(R.string.model_list_select_model))
        }
        if (modelId != null) {
            TextButton(onClick = { onChange(null) }, enabled = enabled) {
                Text(stringResource(R.string.scheduled_job_model_default))
            }
        }
    }
    ModelListSheet(state = picker, onSelect = { onChange(it.id.toString()) })
}

@Composable
internal fun ScheduledJobReplaceModelDialog(
    current: String?,
    save: suspend (String?) -> Boolean,
    onDismiss: () -> Unit,
) {
    var modelId by remember(current) { mutableStateOf(current) }
    val settings = LocalSettings.current
    ScheduledJobSavingDialog(
        title = stringResource(R.string.scheduled_job_model_edit),
        action = stringResource(R.string.scheduled_job_save),
        canSave = modelId != current && (modelId?.let { settings.scheduledJobModel(it) != null } ?: true),
        save = { save(modelId) },
        onDismiss = onDismiss,
    ) { saving ->
        ScheduledJobModelField(modelId, !saving) { modelId = it }
    }
}

@Composable
internal fun ScheduledJobCreateDialog(vm: ScheduledJobsViewModel, onDismiss: () -> Unit) {
    val now = remember { LocalDateTime.now().plusMinutes(5).withSecond(0).withNano(0) }
    var name by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var daily by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(now.toLocalDate()) }
    var time by remember { mutableStateOf(now.toLocalTime()) }
    var modelId by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val settings = LocalSettings.current
    val assistant = settings.scheduledJobAssistant()
    val draft = ScheduledJobDraft(name, prompt, daily, date.toString(), time.toString(), modelId)
    val invalidTime = draft.timing(System.currentTimeMillis()) == null

    ScheduledJobSavingDialog(
        title = stringResource(R.string.scheduled_job_create),
        action = stringResource(R.string.scheduled_job_create),
        canSave = assistant != null && name.isNotBlank() && prompt.isNotBlank() && !invalidTime &&
            (modelId?.let { settings.scheduledJobModel(it) != null } ?: true),
        save = { vm.create(draft) },
        onDismiss = onDismiss,
    ) { saving ->
        OutlinedTextField(
            value = name, onValueChange = { if (it.length <= 80) name = it },
            label = { Text(stringResource(R.string.scheduled_job_name)) },
            modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !saving,
        )
        OutlinedTextField(
            value = prompt, onValueChange = { if (it.length <= 4000) prompt = it },
            label = { Text(stringResource(R.string.scheduled_job_prompt)) },
            modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, enabled = !saving,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.scheduled_job_daily), Modifier.weight(1f))
            SettingsSwitch(checked = daily, onCheckedChange = { daily = it }, enabled = !saving)
        }
        Row {
            if (!daily) {
                TextButton(enabled = !saving, onClick = {
                    DatePickerDialog(context, { _, year, month, day ->
                        date = LocalDate.of(year, month + 1, day)
                    }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
                        datePicker.minDate = System.currentTimeMillis()
                    }.show()
                }) { Text(date.toString()) }
            }
            TextButton(enabled = !saving, onClick = {
                TimePickerDialog(context, { _, hour, minute ->
                    time = LocalTime.of(hour, minute)
                }, time.hour, time.minute, android.text.format.DateFormat.is24HourFormat(context)).show()
            }) { Text(time.toString()) }
        }
        if (invalidTime) Text(
            stringResource(R.string.scheduled_job_future_time),
            color = MaterialTheme.colorScheme.error,
        )
        assistant?.let { Text(stringResource(R.string.scheduled_job_assistant, it.name)) }
        ScheduledJobModelField(modelId, !saving) { modelId = it }
        Text(
            stringResource(R.string.chat_message_tool_schedule_job_warning),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun ScheduledJobSavingDialog(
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
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                content(saving)
                if (failed) Text(
                    stringResource(R.string.scheduled_job_save_failed),
                    color = MaterialTheme.colorScheme.error,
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
