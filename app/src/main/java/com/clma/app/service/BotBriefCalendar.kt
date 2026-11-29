// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/host/brief.ts, server/host/brief-cards.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import com.clma.app.R
import com.clma.app.data.botmode.briefExcerpt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun Context.hasBriefCalendarPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

internal class BotBriefCalendar(private val context: Context) {
    internal data class Event(
        val id: Long,
        val title: String,
        val start: Instant,
        val end: Instant,
        val allDay: Boolean,
    ) {
        val reminderKey: String get() = "${start.toEpochMilli()}:$id"
    }

    suspend fun agenda(day: LocalDate, zone: ZoneId): List<String> {
        val localStart = day.atStartOfDay(zone).toInstant()
        val localEnd = day.plusDays(1).atStartOfDay(zone).toInstant()
        // The calendar provider stores all-day date boundaries at midnight UTC.
        val utcStart = day.atStartOfDay(ZoneOffset.UTC).toInstant()
        val utcEnd = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()
        val format = DateFormat.getTimeFormat(context)
        return events(minOf(localStart, utcStart), maxOf(localEnd, utcEnd))
            .filter { event ->
                val from = if (event.allDay) utcStart else localStart
                val until = if (event.allDay) utcEnd else localEnd
                event.start < until && (event.start >= from || event.end > from)
            }
            .sortedWith(compareBy<Event> { !it.allDay }.thenBy { it.start })
            .map { event ->
                val time = if (event.allDay) context.getString(R.string.bot_brief_calendar_all_day)
                else format.format(Date.from(event.start.coerceAtLeast(localStart)))
                context.getString(R.string.bot_brief_calendar_line, time, briefExcerpt(event.title))
            }
    }

    suspend fun upcoming(now: Instant): List<Event> {
        val until = now.plusSeconds(20 * 60)
        return events(now, until).filter { !it.allDay && it.start > now && it.start <= until }
    }

    private suspend fun events(from: Instant, until: Instant): List<Event> = withContext(Dispatchers.IO) {
        check(context.hasBriefCalendarPermission())
        val projection = arrayOf(
            Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY,
            Instances.STATUS, Instances.SELF_ATTENDEE_STATUS,
        )
        val cursor = checkNotNull(Instances.query(context.contentResolver, projection, from.toEpochMilli(), until.toEpochMilli()))
        cursor.use {
            buildList {
                while (it.moveToNext()) {
                    if (it.getInt(5) == Events.STATUS_CANCELED ||
                        it.getInt(6) == Attendees.ATTENDEE_STATUS_DECLINED
                    ) continue
                    add(
                        Event(
                            id = it.getLong(0),
                            title = it.getString(1).orEmpty().ifBlank { context.getString(R.string.bot_brief_untitled) },
                            start = Instant.ofEpochMilli(it.getLong(2)),
                            end = Instant.ofEpochMilli(it.getLong(3)),
                            allDay = it.getInt(4) != 0,
                        ),
                    )
                }
            }
        }
    }
}
