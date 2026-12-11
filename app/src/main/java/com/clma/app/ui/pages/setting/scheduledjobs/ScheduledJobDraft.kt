package com.clma.app.ui.pages.setting.scheduledjobs

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

internal data class ScheduledJobDraft(
    val name: String,
    val prompt: String,
    val daily: Boolean,
    val date: String,
    val time: String,
    val modelId: String?,
) {
    fun timing(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): ScheduledJobTiming? {
        val parsedTime = runCatching { LocalTime.parse(time.trim(), timeFormat) }.getOrNull() ?: return null
        if (daily) return ScheduledJobTiming(cronExpression = "${parsedTime.minute} ${parsedTime.hour} * * *")
        val parsedDate = runCatching { LocalDate.parse(date.trim()) }.getOrNull() ?: return null
        val local = parsedDate.atTime(parsedTime)
        // Don’t silently move a one-time task across a daylight-saving gap.
        val offset = zone.rules.getValidOffsets(local).firstOrNull() ?: return null
        val at = local.toInstant(offset).toEpochMilli()
        return if (at > nowMs) ScheduledJobTiming(atUnixMs = at) else null
    }
}

internal data class ScheduledJobTiming(
    val atUnixMs: Long? = null,
    val cronExpression: String? = null,
)
