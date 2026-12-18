package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.calendar.LinkedEvent
import kotlin.time.Instant

const val MAX_TITLE_LENGTH = 200

/** As much as the server stores. */
const val MAX_NOTES_LENGTH = 5000

enum class PlaceTrigger { Arrive, Leave }

enum class DeadlineAction { Ring, Notify }

/** What the phone does to get the user's attention. */
enum class Alert { Start, Deadline, Ring }

data class Reminder(
    val id: String,
    val title: String,
    val notes: String = "",
    /** Nothing happens before this time, even when already at the place. */
    val notBefore: Instant? = null,
    val place: Place? = null,
    val placeTrigger: PlaceTrigger = PlaceTrigger.Arrive,
    val deadline: Instant? = null,
    val deadlineAction: DeadlineAction = DeadlineAction.Ring,
    val completedAt: Instant? = null,
    val alerts: AlertState = AlertState(),
    /** "Be at [place] by a time". Then the leave time works like a ringing deadline, with "get ready" before it. */
    val trip: Trip? = null,
    /** Instead of [place]: whichever store of a chain or type the user stays at. Only on arrival. */
    val anyStore: AnyStore? = null,
    /** The calendar event this came from. Only known on the phone that has the calendar, so never synced. */
    val linkedEvent: LinkedEvent? = null,
) {
    val isDone get() = completedAt != null

    /** True when reaching a place starts the reminder: one place, or any store of a kind. */
    val hasPlace get() = place != null || anyStore != null

    /**
     * The title as lists and alerts show it. The form reads as a sentence ("Remind me to pack swim bag"), so titles
     * are often typed in lowercase. They are stored as typed and only start with a capital letter where they stand alone.
     */
    val displayTitle get() = title.replaceFirstChar { it.titlecase() }

    /** For a trip, "get ready" shortly before the leave time. */
    private val startAt get() = trip?.let { it.leaveAt(alerts.leaveAt) - GET_READY_BEFORE } ?: notBefore

    /** For a trip, the leave time. */
    val dueAt get() = trip?.leaveAt(alerts.leaveAt) ?: deadline

    /** A start that depends on time only, not on reaching a place. */
    private val startsByTime get() = !hasPlace || trip != null

    /** The place only matters from the start time on, and only until it has been reached once. */
    fun isWaitingForPlace(now: Instant) = !isDone && trip == null && hasPlace && alerts.startedAt == null &&
        (notBefore == null || notBefore <= now)

    /** When the travel time has to be looked up, or null when that isn't needed (any more). */
    fun nextTripCheck(): Instant? {
        if (isDone || trip == null || place == null || alerts.deadlineAlertedAt != null) return null
        return trip.nextCheck(alerts.leaveAt, alerts.tripCheckedAt)
    }

    /** True when the user can do it now, or should have done it already. */
    fun isCurrent(now: Instant): Boolean = when {
        isDone || isSnoozed(now) -> false
        alerts.startedAt != null -> true
        dueAt != null && dueAt!! <= now -> true
        else -> startsByTime && startAt != null && startAt!! <= now
    }

    fun isSnoozed(now: Instant) = alerts.snoozedUntil != null && alerts.snoozedUntil > now

    /** The alert that has to happen now. Arriving at or leaving a place is reported separately. */
    fun dueAlert(now: Instant): Alert? {
        val atDeadline = if (trip != null || deadlineAction == DeadlineAction.Ring) Alert.Ring else Alert.Deadline
        val due = dueAt
        val start = startAt
        return when {
            isDone -> null
            due != null && due <= now && alerts.deadlineAlertedAt == null -> atDeadline
            alerts.snoozedUntil != null -> when {
                alerts.snoozedUntil > now -> null
                alerts.deadlineAlertedAt != null -> atDeadline
                else -> Alert.Start
            }
            startsByTime && start != null && start <= now && alerts.startedAt == null -> Alert.Start
            else -> null
        }
    }

    /** When to look at this reminder again. */
    fun nextWakeUp(now: Instant): Instant? {
        if (isDone) return null
        return listOfNotNull(
            dueAt.takeIf { alerts.deadlineAlertedAt == null },
            alerts.snoozedUntil,
            startAt.takeIf { alerts.startedAt == null },
        ).filter { it > now }.plus(listOfNotNull(nextTripCheck()?.let { maxOf(it, now) })).minOrNull()
    }
}

/** What this phone has already done for a reminder. Never synced, because every phone alerts on its own. */
data class AlertState(
    val startedAt: Instant? = null,
    val deadlineAlertedAt: Instant? = null,
    val snoozedUntil: Instant? = null,
    /** The latest leave time this phone worked out for a trip, from where it was at the time. */
    val leaveAt: Instant? = null,
    /** When this phone last tried to work out the leave time, also when that failed. */
    val tripCheckedAt: Instant? = null,
)

fun AlertState.after(alert: Alert, now: Instant) = when (alert) {
    Alert.Start -> copy(startedAt = startedAt ?: now, snoozedUntil = null)
    Alert.Deadline, Alert.Ring -> copy(deadlineAlertedAt = deadlineAlertedAt ?: now, snoozedUntil = null)
}

/** Returns the title to store, or null when there is nothing to save. */
fun normalizeTitle(input: String): String? =
    input.trim().take(MAX_TITLE_LENGTH).trim().ifEmpty { null }
