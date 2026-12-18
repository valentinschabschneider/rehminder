package com.valentinschabschneider.rehminder.calendar

import kotlin.time.Instant

/** The calendars on this phone, read only. Every call returns nothing without the calendar permission. */
interface Calendars {
    /** False until the user allowed reading the calendar. */
    val isAllowed: Boolean

    /** The calendars the phone shows, for the on and off switches. */
    suspend fun calendars(): List<CalendarInfo>

    /** Events that start between [from] and [until], skipping the calendars in [hidden]. Sorted by start. */
    suspend fun upcoming(from: Instant, until: Instant, hidden: Set<String>): List<CalendarEvent>

    /** What became of the event a reminder came from. */
    suspend fun find(link: EventLink): EventLookup
}

data class CalendarInfo(val id: String, val name: String, val account: String)

data class CalendarEvent(
    val link: EventLink,
    val calendarId: String,
    val title: String,
    /** As typed into the calendar, such as "Dentist, Amstetten". Null when empty. */
    val location: String?,
    val begin: Instant,
    val allDay: Boolean,
)

/**
 * Points to one event on this phone. Calendar IDs only mean something on the phone that has the calendar, so the link
 * is never synced. For a repeating event, [originalBegin] says which occurrence it is.
 */
data class EventLink(val eventId: Long, val originalBegin: Instant)

sealed interface EventLookup {
    data class Found(val event: CalendarEvent) : EventLookup

    /** Deleted or cancelled. */
    data object Gone : EventLookup

    /** Can't be told right now, for example without the permission. Then nothing changes. */
    data object Unknown : EventLookup
}

/** Events with a location first, because those can become "Be there by" reminders. */
fun List<CalendarEvent>.locatedFirst() = sortedWith(compareBy({ it.location == null }, { it.begin }))

/** The event a reminder came from, and the start time it had when last looked at. */
data class LinkedEvent(val link: EventLink, val seenBegin: Instant)
