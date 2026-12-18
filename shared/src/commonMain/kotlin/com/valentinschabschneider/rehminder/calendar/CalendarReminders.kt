package com.valentinschabschneider.rehminder.calendar

import com.valentinschabschneider.rehminder.domain.MAX_TITLE_LENGTH
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.ReminderEngine
import com.valentinschabschneider.rehminder.data.ReminderRepository
import com.valentinschabschneider.rehminder.domain.TravelMode
import com.valentinschabschneider.rehminder.domain.Trip
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** How far ahead the New reminder screen offers events. */
val CALENDAR_DAYS_AHEAD = 7.days

/** An all-day event has no time, so its reminder is due in the morning of that day. */
private const val ALL_DAY_HOUR = 9

/** When a reminder from this event is due: the start, or the morning of an all-day event. */
fun CalendarEvent.dueAt(zone: TimeZone = TimeZone.currentSystemDefault()): Instant =
    if (!allDay) begin else begin.toLocalDateTime(zone).date.atTime(ALL_DAY_HOUR, 0).toInstant(zone)

/**
 * Fills the form from an event. With a location it becomes "Be there by" the start, and the user still picks the
 * place. Without one, the start becomes the deadline. Nothing else in the form is kept.
 */
fun Reminder.filledFrom(event: CalendarEvent, mode: TravelMode, zone: TimeZone = TimeZone.currentSystemDefault()): Reminder {
    val due = event.dueAt(zone)
    val base = copy(
        title = event.title.ifEmpty { event.location.orEmpty() }.take(MAX_TITLE_LENGTH),
        place = null,
        anyStore = null,
        notBefore = null,
        linkedEvent = LinkedEvent(event.link, due),
    )
    return if (event.location != null) {
        base.copy(trip = Trip(arriveBy = due, mode = mode), deadline = null, placeTrigger = PlaceTrigger.Arrive)
    } else {
        base.copy(trip = null, deadline = due)
    }
}

/** Moves every time of the reminder by [shift], so that times the user changed keep their distance to the event. */
fun Reminder.shiftedBy(shift: Duration) = copy(
    notBefore = notBefore?.plus(shift),
    deadline = deadline?.plus(shift),
    trip = trip?.let { it.copy(arriveBy = it.arriveBy + shift) },
)

/** Tells the user that a reminder went away together with its event. */
fun interface EventNotices {
    suspend fun reminderRemoved(reminder: Reminder)
}

/** Keeps reminders in step with the events they came from: a moved event moves them, a deleted one removes them. */
class EventFollower(
    private val repository: ReminderRepository,
    private val calendars: Calendars,
    private val engine: ReminderEngine,
    private val notices: EventNotices,
) {
    suspend fun follow(zone: TimeZone = TimeZone.currentSystemDefault()) {
        if (!calendars.isAllowed) return
        for (reminder in repository.open()) {
            val linked = reminder.linkedEvent ?: continue
            when (val lookup = calendars.find(linked.link)) {
                EventLookup.Unknown -> Unit
                EventLookup.Gone -> {
                    engine.delete(reminder.id)
                    notices.reminderRemoved(reminder)
                }
                is EventLookup.Found -> {
                    val due = lookup.event.dueAt(zone)
                    if (due == linked.seenBegin) continue
                    engine.save(reminder.shiftedBy(due - linked.seenBegin).copy(linkedEvent = linked.copy(seenBegin = due)))
                }
            }
        }
    }
}
