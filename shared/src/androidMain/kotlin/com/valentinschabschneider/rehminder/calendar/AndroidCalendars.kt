package com.valentinschabschneider.rehminder.calendar

import android.Manifest.permission.READ_CALENDAR
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract.Calendars as CalendarTable
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import com.valentinschabschneider.rehminder.orNull
import java.util.TimeZone
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads Android's calendar provider, which holds Google Calendar and every other calendar synced to the phone. */
class AndroidCalendars(private val context: Context) : Calendars {
    private val resolver get() = context.contentResolver

    override val isAllowed get() = context.checkSelfPermission(READ_CALENDAR) == PERMISSION_GRANTED

    override suspend fun calendars(): List<CalendarInfo> = read(emptyList()) {
        query(
            CalendarTable.CONTENT_URI,
            arrayOf(CalendarTable._ID, CalendarTable.CALENDAR_DISPLAY_NAME, CalendarTable.ACCOUNT_NAME),
            "${CalendarTable.VISIBLE} = 1",
            null,
            "${CalendarTable.ACCOUNT_NAME}, ${CalendarTable.CALENDAR_DISPLAY_NAME}",
        ).use { cursor ->
            cursor.map { CalendarInfo(it.getLong(0).toString(), it.getString(1).orEmpty(), it.getString(2).orEmpty()) }
        }
    }

    override suspend fun upcoming(from: Instant, until: Instant, hidden: Set<String>): List<CalendarEvent> =
        read(emptyList()) {
            instances(from, until, "${Instances.VISIBLE} = 1", emptyArray())
                .filter { it.calendarId !in hidden }
                // An all-day event starts at local midnight, which can be before [from] on its own day.
                .filter { it.allDay || it.begin >= from }
        }

    override suspend fun find(link: EventLink): EventLookup = read(EventLookup.Unknown) {
        val lookup = lookUp(link)
        // Without any calendar, its account is just being added again, for example. That says nothing about the event.
        if (lookup == EventLookup.Gone && !hasCalendars()) EventLookup.Unknown else lookup
    }

    private fun hasCalendars() =
        query(CalendarTable.CONTENT_URI, arrayOf(CalendarTable._ID), null, null, null).use { it.count > 0 }

    private fun lookUp(link: EventLink): EventLookup {
        val event = query(
            ContentUris.withAppendedId(Events.CONTENT_URI, link.eventId),
            arrayOf(Events.DELETED, Events.STATUS, Events.RRULE, Events.RDATE, Events.DTSTART),
            null,
            null,
            null,
        ).use { if (it.moveToFirst()) EventRow(it.getInt(0) == 1, it.getIntOrNull(1), it.getString(2), it.getString(3), it.getLong(4)) else null }
            ?: return EventLookup.Gone
        if (event.deleted || event.status == Events.STATUS_CANCELED) return EventLookup.Gone

        // A moved or cancelled occurrence of a repeating event becomes an event of its own.
        if (event.repeats) {
            val exception = exceptionOf(link)
            if (exception != null) return exception
        }

        // Instances can only be read for a time range: around the occurrence, or around where a single event is now.
        val near = if (event.repeats) link.originalBegin else Instant.fromEpochMilliseconds(event.start)
        val match = instances(near - 2.days, near + 2.days, "${Instances.EVENT_ID} = ?", arrayOf(link.eventId.toString()))
            .firstOrNull { !event.repeats || it.link.originalBegin == link.originalBegin }
        return match?.let { EventLookup.Found(it) } ?: EventLookup.Gone
    }

    private fun exceptionOf(link: EventLink): EventLookup? {
        val id = query(
            Events.CONTENT_URI,
            arrayOf(Events._ID, Events.DELETED, Events.STATUS),
            "${Events.ORIGINAL_ID} = ? AND ${Events.ORIGINAL_INSTANCE_TIME} = ?",
            arrayOf(link.eventId.toString(), link.originalBegin.toEpochMilliseconds().toString()),
            null,
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            if (cursor.getInt(1) == 1 || cursor.getIntOrNull(2) == Events.STATUS_CANCELED) return EventLookup.Gone
            cursor.getLong(0)
        }
        val start = query(
            ContentUris.withAppendedId(Events.CONTENT_URI, id),
            arrayOf(Events.DTSTART),
            null,
            null,
            null,
        ).use { if (it.moveToFirst()) Instant.fromEpochMilliseconds(it.getLong(0)) else null } ?: return EventLookup.Gone
        val moved = instances(start - 2.days, start + 2.days, "${Instances.EVENT_ID} = ?", arrayOf(id.toString()))
            .firstOrNull() ?: return EventLookup.Gone
        // Keep pointing at the occurrence of the repeating event, so that it is found the same way next time.
        return EventLookup.Found(moved.copy(link = link))
    }

    private fun instances(from: Instant, until: Instant, selection: String, args: Array<String>): List<CalendarEvent> {
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from.toEpochMilliseconds())
            ContentUris.appendId(it, until.toEpochMilliseconds())
        }.build()
        return query(
            uri,
            arrayOf(
                Instances.EVENT_ID,
                Instances.BEGIN,
                Instances.CALENDAR_ID,
                Instances.TITLE,
                Instances.EVENT_LOCATION,
                Instances.ALL_DAY,
                Instances.STATUS,
                Instances.ORIGINAL_INSTANCE_TIME,
            ),
            selection,
            args,
            "${Instances.BEGIN} ASC",
        ).use { cursor ->
            cursor.map {
                if (it.getIntOrNull(6) == Events.STATUS_CANCELED) return@map null
                val allDay = it.getInt(5) == 1
                val begin = it.getLong(1).let { millis -> if (allDay) localMidnight(millis) else millis }
                CalendarEvent(
                    link = EventLink(it.getLong(0), Instant.fromEpochMilliseconds(it.getLong(1))),
                    calendarId = it.getLong(2).toString(),
                    title = it.getString(3)?.trim().orEmpty(),
                    location = it.getString(4)?.trim()?.ifEmpty { null },
                    begin = Instant.fromEpochMilliseconds(begin),
                    allDay = allDay,
                )
            }.filterNotNull()
        }
    }

    /** No cursor means that the calendar provider failed, which is not the same as finding nothing. See [read]. */
    private fun query(uri: Uri, columns: Array<String>, selection: String?, args: Array<String>?, order: String?): Cursor =
        checkNotNull(resolver.query(uri, columns, selection, args, order)) { "The calendar can't be read" }

    /** All-day events are stored at midnight UTC. On this phone the day starts at local midnight. */
    private fun localMidnight(utcMillis: Long) = utcMillis - TimeZone.getDefault().getOffset(utcMillis)

    /** Returns [fallback] without the permission, and when anything in [block] fails. */
    private suspend fun <T> read(fallback: T, block: () -> T): T {
        if (!isAllowed) return fallback
        return withContext(Dispatchers.IO) { orNull(block) ?: fallback }
    }

    private class EventRow(val deleted: Boolean, val status: Int?, rrule: String?, rdate: String?, val start: Long) {
        val repeats = !rrule.isNullOrEmpty() || !rdate.isNullOrEmpty()
    }
}

private inline fun <T> Cursor.map(transform: (Cursor) -> T): List<T> {
    val result = ArrayList<T>(count)
    while (moveToNext()) result += transform(this)
    return result
}

private fun Cursor.getIntOrNull(index: Int) = if (isNull(index)) null else getInt(index)
