package com.clma.app.ui.pages.setting.scheduledjobs

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.widget.TimePicker
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.ai.scheduledJobModel
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsDivider
import com.clma.app.ui.theme.SettingsSwitch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@Composable
internal fun ScheduledJobCreateDialog(vm: ScheduledJobsViewModel, onDismiss: () -> Unit) {
    val now = remember { LocalDateTime.now().plusMinutes(5).withSecond(0).withNano(0) }
    val nameField = remember { TextFieldState() }
    val promptField = remember { TextFieldState() }
    val nameLimit = remember { InputTransformation.maxLength(80) }
    val promptLimit = remember { InputTransformation.maxLength(4000) }
    val name = nameField.text.toString()
    val prompt = promptField.text.toString()
    var daily by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(now.toLocalDate()) }
    var time by remember { mutableStateOf(now.toLocalTime()) }
    var modelId by remember { mutableStateOf<String?>(null) }
    var activePicker by remember { mutableStateOf<SchedulePicker?>(null) }

    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val is24Hour = DateFormat.is24HourFormat(context)
    val settings = LocalSettings.current
    val assistant = settings.scheduledJobAssistant()
    val draft = ScheduledJobDraft(name, prompt, daily, date.toString(), time.toString(), modelId)
    val invalidTime = draft.timing(System.currentTimeMillis()) == null
    val typography = MiuixTheme.textStyles
    val colors = MiuixTheme.colorScheme

    val dark = LocalDarkMode.current
    activePicker?.let { picker ->
        DisposableEffect(context, picker, dark, is24Hour) {
            val dialog = when (picker) {
                SchedulePicker.DATE -> DatePickerDialog(context, { _, year, month, day ->
                    date = LocalDate.of(year, month + 1, day)
                }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
                    datePicker.minDate = System.currentTimeMillis()
                }
                SchedulePicker.TIME -> {
                    val theme = if (dark) android.R.style.Theme_Material_Dialog_Alert
                        else android.R.style.Theme_Material_Light_Dialog_Alert
                    val builder = AlertDialog.Builder(context, theme)
                    val view = LayoutInflater.from(builder.context)
                        .inflate(R.layout.scheduled_job_time_picker, null, false)
                    val numbers = view.findViewById<TimePicker>(R.id.scheduled_job_time_spinner)
                    numbers.setIs24HourView(is24Hour)
                    numbers.hour = time.hour
                    numbers.minute = time.minute
                    builder.setTitle(R.string.scheduled_job_create_time)
                        .setView(view)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            numbers.clearFocus()
                            time = LocalTime.of(numbers.hour, numbers.minute)
                        }
                        .create()
                }
            }
            dialog.setOnDismissListener { activePicker = null }
            dialog.show()
            onDispose {
                dialog.setOnDismissListener(null)
                dialog.dismiss()
            }
        }
    }

    ScheduledJobSavingDialog(
        title = stringResource(R.string.scheduled_job_create),
        action = stringResource(R.string.scheduled_job_create),
        canSave = assistant != null && name.isNotBlank() && prompt.isNotBlank() && !invalidTime &&
            (modelId?.let { settings.scheduledJobModel(it) != null } ?: true),
        save = { vm.create(draft) },
        onDismiss = onDismiss,
    ) { saving ->
        TextField(
            state = nameField,
            inputTransformation = nameLimit,
            textStyle = typography.main.copy(color = colors.onSecondaryContainer),
            label = stringResource(R.string.scheduled_job_name),
            modifier = Modifier.fillMaxWidth(),
            lineLimits = TextFieldLineLimits.SingleLine,
            enabled = !saving,
        )
        TextField(
            state = promptField,
            inputTransformation = promptLimit,
            textStyle = typography.main.copy(color = colors.onSecondaryContainer),
            label = stringResource(R.string.scheduled_job_prompt),
            modifier = Modifier.fillMaxWidth(),
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 4),
            enabled = !saving,
        )
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = stringResource(R.string.setting_page_scheduled_jobs_section_schedule),
                modifier = Modifier.padding(horizontal = 3.dp),
                style = typography.footnote1.copy(fontWeight = FontWeight.SemiBold),
                color = SettingsDesign.secondary(),
            )
            Column(
                Modifier.fillMaxWidth().clip(SettingsDesign.CardShape).background(colors.surfaceVariant),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = SettingsDesign.RowHeight)
                        .toggleable(daily, enabled = !saving, role = Role.Switch, onValueChange = { daily = it })
                        .padding(horizontal = 13.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.scheduled_job_daily),
                        modifier = Modifier.weight(1f),
                        style = typography.body2,
                        color = if (saving) colors.disabledOnSurface else colors.onSurface,
                    )
                    SettingsSwitch(checked = daily, onCheckedChange = null, enabled = !saving)
                }
                if (!daily) {
                    SettingsDivider(Modifier.padding(horizontal = 13.dp))
                    val localizedDate = remember(date, locale) {
                        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
                    }
                    ScheduledJobDateTimeRow(
                        label = stringResource(R.string.scheduled_job_create_date),
                        value = localizedDate,
                        picker = SchedulePicker.DATE,
                        enabled = !saving,
                    ) { activePicker = SchedulePicker.DATE }
                }
                SettingsDivider(Modifier.padding(horizontal = 13.dp))
                val localizedTime = remember(time, locale, is24Hour) {
                    scheduleClockLabel(time, locale, is24Hour)
                }
                ScheduledJobDateTimeRow(
                    label = stringResource(R.string.scheduled_job_create_time),
                    value = localizedTime,
                    picker = SchedulePicker.TIME,
                    enabled = !saving,
                ) { activePicker = SchedulePicker.TIME }
            }
            if (invalidTime) Text(
                text = stringResource(R.string.scheduled_job_future_time),
                modifier = Modifier.padding(horizontal = 3.dp),
                style = typography.footnote1,
                color = colors.error,
            )
        }
        assistant?.let {
            Text(
                text = stringResource(R.string.scheduled_job_assistant, it.name),
                style = typography.body2,
                color = SettingsDesign.secondary(),
            )
        }
        ScheduledJobModelField(modelId, !saving) { modelId = it }
        Text(
            text = stringResource(R.string.chat_message_tool_schedule_job_warning),
            style = typography.footnote2,
            color = colors.error,
        )
    }
}

private enum class SchedulePicker { DATE, TIME }

/** Format only the displayed clock. The draft continues to carry a locale-independent LocalTime. */
internal fun scheduleClockLabel(time: LocalTime, locale: Locale, is24Hour: Boolean, seconds: Boolean = false): String {
    val skeleton = (if (is24Hour) "Hm" else "hm") + if (seconds) "s" else ""
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
    // An arbitrary UTC date prevents formatting a valid wall-clock time through a DST transition.
    val clock = Calendar.getInstance(TimeZone.getTimeZone("UTC"), locale).apply {
        clear()
        set(2000, Calendar.JANUARY, 1, time.hour, time.minute, time.second)
    }
    return DateFormat.format(pattern, clock).toString()
}

@Composable
private fun ScheduledJobDateTimeRow(
    label: String,
    value: String,
    picker: SchedulePicker,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val typography = MiuixTheme.textStyles
    val colors = MiuixTheme.colorScheme
    val accent = if (enabled) colors.primary else colors.disabledOnSurface
    val secondary = if (enabled) SettingsDesign.secondary() else colors.disabledOnSurface
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(34.dp).background(accent.copy(alpha = .12f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(18.dp)) {
                val unit = size.minDimension / 18f
                val stroke = Stroke(width = 1.55f * unit, cap = StrokeCap.Round)
                fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
                if (picker == SchedulePicker.DATE) {
                    drawRoundRect(accent, at(2.4f, 4f), Size(13.2f * unit, 11.9f * unit),
                        CornerRadius(2f * unit), style = stroke)
                    drawLine(accent, at(3f, 7.5f), at(15f, 7.5f), stroke.width, StrokeCap.Round)
                    drawLine(accent, at(6f, 2.5f), at(6f, 5.5f), stroke.width, StrokeCap.Round)
                    drawLine(accent, at(12f, 2.5f), at(12f, 5.5f), stroke.width, StrokeCap.Round)
                } else {
                    drawCircle(accent, radius = 6.9f * unit, center = at(9f, 9f), style = stroke)
                    drawLine(accent, at(9f, 5f), at(9f, 9f), stroke.width, StrokeCap.Round)
                    drawLine(accent, at(9f, 9f), at(12f, 10.6f), stroke.width, StrokeCap.Round)
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(text = label, style = typography.footnote1, color = secondary)
            Text(text = value, style = typography.body2.copy(fontWeight = FontWeight.Medium), color = accent)
        }
        Canvas(Modifier.size(12.dp)) {
            val start = size.width * if (isRtl) .65f else .35f
            val end = size.width - start
            val center = Offset(end, size.height * .5f)
            drawLine(secondary, Offset(start, size.height * .2f), center, 1.5.dp.toPx(), StrokeCap.Round)
            drawLine(secondary, center, Offset(start, size.height * .8f), 1.5.dp.toPx(), StrokeCap.Round)
        }
    }
}
