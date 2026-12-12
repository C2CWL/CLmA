package com.clma.app.ui.pages.setting.scheduledjobs

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.data.db.entity.ScheduledJobEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun summariseSchedule(job: ScheduledJobEntity): String = when (job.scheduleType) {
    "once" -> job.atUnixMs?.let {
        stringResource(R.string.scheduled_job_ui_once_at, formatAbsoluteForDetail(it, job.timezone, seconds = it % 60000L != 0L))
    } ?: stringResource(R.string.scheduled_job_ui_once_no_time)
    "cron" -> when (val plan = parseScheduledCron(job.cronExpression)) {
        is ScheduledCron.Time -> {
            val time = scheduledClockLabel(plan.time)
            if (plan.days.isEmpty()) stringResource(R.string.scheduled_job_ui_daily_at, time)
            else {
                val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
                val names = plan.days.joinToString(stringResource(R.string.scheduled_job_ui_list_separator)) {
                    it.getDisplayName(TextStyle.SHORT, locale)
                }
                stringResource(R.string.scheduled_job_ui_weekdays_at, names, time)
            }
        }
        is ScheduledCron.Interval -> when (plan.unit) {
            "m" -> stringResource(R.string.scheduled_job_ui_minutes, plan.count)
            "h" -> stringResource(R.string.scheduled_job_ui_hours, plan.count)
            "s" -> stringResource(R.string.scheduled_job_ui_seconds, plan.count)
            else -> stringResource(R.string.scheduled_job_ui_days, plan.count)
        }
        is ScheduledCron.Named -> {
            val midnight = scheduledClockLabel(LocalTime.MIDNIGHT)
            stringResource(if (plan.monthly) R.string.scheduled_job_ui_monthly else R.string.scheduled_job_ui_yearly, midnight)
        }
        null -> job.cronExpression?.trim()?.takeIf(String::isNotEmpty)?.let {
            stringResource(R.string.scheduled_job_ui_custom_cron, it)
        } ?: stringResource(R.string.scheduled_job_ui_unscheduled)
    }
    else -> job.scheduleType
}

@Composable
fun modeLabel(job: ScheduledJobEntity): String = when (job.mode) {
    "llm" -> stringResource(R.string.scheduled_job_ui_mode_model)
    "direct" -> stringResource(R.string.scheduled_job_ui_mode_tools)
    else -> job.mode
}

@Composable
fun formatAbsoluteForDetail(ms: Long, timezone: String? = null, seconds: Boolean = true): String {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val zone = timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
    val local = Instant.ofEpochMilli(ms).atZone(zone)
    val day = local.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    return stringResource(R.string.scheduled_job_ui_date_time, day, scheduledClockLabel(local.toLocalTime(), seconds))
}

@Composable
private fun scheduledClockLabel(time: LocalTime, seconds: Boolean = false): String {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val context = LocalContext.current
    return scheduleClockLabel(time, locale, DateFormat.is24HourFormat(context), seconds)
}
