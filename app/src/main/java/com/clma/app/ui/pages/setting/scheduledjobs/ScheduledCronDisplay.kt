package com.clma.app.ui.pages.setting.scheduledjobs

import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Locale

// Display only: never feed this presentation parser back into scheduling or task updates.
internal sealed interface ScheduledCron {
    data class Time(val time: LocalTime, val days: List<DayOfWeek> = emptyList()) : ScheduledCron
    data class Interval(val count: Int, val unit: String) : ScheduledCron
    data class Named(val monthly: Boolean) : ScheduledCron
}

private val interval = Regex("@every\\s+(\\d+)([smhd])")
private val step = Regex("\\*/(\\d+)")
private val shortDays = DayOfWeek.entries.associateBy { it.name.take(3) }

internal fun parseScheduledCron(raw: String?): ScheduledCron? {
    val expr = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
    when (expr) {
        "@hourly" -> return ScheduledCron.Interval(1, "h")
        "@daily", "@midnight" -> return ScheduledCron.Time(LocalTime.MIDNIGHT)
        "@weekly" -> return ScheduledCron.Time(LocalTime.MIDNIGHT, listOf(DayOfWeek.SUNDAY))
        "@monthly" -> return ScheduledCron.Named(true)
        "@yearly", "@annually" -> return ScheduledCron.Named(false)
    }
    interval.matchEntire(expr)?.let { match ->
        val (value, unit) = match.destructured
        return value.toIntOrNull()?.takeIf { it > 0 }?.let { ScheduledCron.Interval(it, unit) }
    }
    val parts = expr.split(Regex("\\s+"))
    if (parts.size != 5 || parts[2] != "*" || parts[3] != "*") return null
    val minute = parts[0]
    val hour = parts[1]
    val weekday = parts[4]
    if (weekday == "*") {
        val which = when {
            hour == "*" -> minute to "m"
            minute == "0" -> hour to "h"
            else -> null
        }
        which?.let { (value, unit) ->
            step.matchEntire(value)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..(if (unit == "m") 59 else 23) }?.let {
                return ScheduledCron.Interval(it, unit)
            }
        }
    }
    val mm = minute.toIntOrNull()?.takeIf { it in 0..59 } ?: return null
    val hh = hour.toIntOrNull()?.takeIf { it in 0..23 } ?: return null
    if (weekday == "*") return ScheduledCron.Time(LocalTime.of(hh, mm))
    val days = weekday.split(',').map { part ->
        val n = part.toIntOrNull()
        when {
            n == null -> shortDays[part.uppercase(Locale.ROOT)] ?: return null
            n == 0 || n == 7 -> DayOfWeek.SUNDAY
            n in 1..6 -> DayOfWeek.of(n)
            else -> return null
        }
    }.distinct()
    return ScheduledCron.Time(LocalTime.of(hh, mm), days)
}
