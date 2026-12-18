package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.calendar.LinkedEvent
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atDate
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

const val MAX_TITLE_LENGTH = 200

/** As much as the server stores. */
const val MAX_NOTES_LENGTH = 5000

enum class PlaceTrigger { Arrive, Leave }

enum class DeadlineAction { Ring, Notify }

/** What the phone does to get the user's attention. */
enum class Alert {
    Start,
    Deadline,
    Ring,

    /** Comes back between the start and the deadline. */
    Nudge,

    /** Shortly before the deadline, with sound. */
    Warning,
}

/** How hard a reminder pushes between its start and its deadline. */
enum class Nag(
    /** The shortest time between two nudges. */
    val minGap: Duration,
    /** Whether nudges play a sound. The warning before the deadline always does. */
    val loud: Boolean,
) {
    Off(Duration.INFINITE, loud = false),
    Gently(4.hours, loud = false),
    Hard(1.hours, loud = true),
}

/** How long before the deadline the warning comes. */
val WARN_BEFORE = 1.hours

/** Nobody wants to be nudged at night. A time in between moves to the morning. */
private val QUIET_FROM = LocalTime(22, 0)
private val QUIET_UNTIL = LocalTime(8, 0)

/** [time], or the end of the night when [time] is at night. */
internal fun afterQuietHours(time: Instant, zone: TimeZone): Instant {
    val local = time.toLocalDateTime(zone)
    return when {
        local.time >= QUIET_FROM -> QUIET_UNTIL.atDate(local.date).toInstant(zone) + 1.days
        local.time < QUIET_UNTIL -> QUIET_UNTIL.atDate(local.date).toInstant(zone)
        else -> time
    }
}

private fun isQuiet(time: Instant, zone: TimeZone) = afterQuietHours(time, zone) != time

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
    val nag: Nag = Nag.Gently,
    /** Comes back on a schedule. Needs a time: a start, a deadline or a trip. */
    val repeat: Repeat? = null,
    /** The date this reminder gets ready for, such as a birthday. */
    val occasion: Occasion? = null,
    /** Where a repeating reminder's clock times count, such as "Europe/Vienna". The times themselves are instants. */
    val timeZone: String? = null,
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
    fun isCurrent(now: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): Boolean {
        if (isDone || isSnoozed(now)) return false
        if (alerts.startedAt != null || dueAt?.let { it <= now } == true) return true
        if (!startsByTime) return false
        val start = startAt
        return when {
            start != null -> start <= now
            // Only a deadline: it can be done right away. A repeating one waits for its day, or it would be back
            // the moment it's done.
            deadline != null -> repeat == null || beginsAt(zone)!! <= now
            else -> false
        }
    }

    fun isSnoozed(now: Instant) = alerts.snoozedUntil != null && alerts.snoozedUntil > now

    /**
     * When to warn that the deadline is close, or null when there's no warning (any more). Not at night, and not
     * before the reminder can start.
     */
    fun warningAt(zone: TimeZone): Instant? {
        if (nag == Nag.Off || trip != null || deadline == null) return null
        if (alerts.warnedAt != null || alerts.deadlineAlertedAt != null) return null
        val at = deadline - WARN_BEFORE
        if (notBefore != null && notBefore > at) return null
        return at.takeUnless { isQuiet(it, zone) }
    }

    /**
     * When to come back on its own after it was last shown: when half of the remaining time has passed, but
     * not sooner than the nag allows and not at night. The warning before the deadline ends the nudges.
     */
    fun nudgeAt(now: Instant, zone: TimeZone): Instant? {
        if (nag == Nag.Off || trip != null || deadline == null || isDone) return null
        if (alerts.warnedAt != null || alerts.deadlineAlertedAt != null) return null
        val last = alerts.shownAt ?: alerts.startedAt ?: return null
        val planned = afterQuietHours(last + maxOf((deadline - last) / 2, nag.minGap), zone)
        // Late, for example after the phone was off: then now, unless it's night.
        val at = if (planned <= now) afterQuietHours(now, zone) else planned
        // While snoozed, the end of the snooze shows it again anyway.
        if (alerts.snoozedUntil != null && at < alerts.snoozedUntil) return null
        return at.takeIf { it < deadline - WARN_BEFORE }
    }

    private fun isWarningDue(now: Instant, zone: TimeZone) = warningAt(zone)?.let { it <= now } == true

    /** The alert that has to happen now. Arriving at or leaving a place is reported separately. */
    fun dueAlert(now: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): Alert? {
        val atDeadline = if (trip != null || deadlineAction == DeadlineAction.Ring) Alert.Ring else Alert.Deadline
        val due = dueAt
        val start = startAt
        return when {
            isDone -> null
            due != null && due <= now && alerts.deadlineAlertedAt == null -> atDeadline
            alerts.snoozedUntil != null -> when {
                alerts.snoozedUntil > now -> null
                alerts.deadlineAlertedAt != null -> atDeadline
                isWarningDue(now, zone) -> Alert.Warning
                else -> Alert.Start
            }
            startsByTime && start != null && start <= now && alerts.startedAt == null -> Alert.Start
            isWarningDue(now, zone) -> Alert.Warning
            nudgeAt(now, zone)?.let { it <= now } == true -> Alert.Nudge
            else -> null
        }
    }

    /** When to look at this reminder again. */
    fun nextWakeUp(now: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): Instant? {
        if (isDone) return null
        return listOfNotNull(
            dueAt.takeIf { alerts.deadlineAlertedAt == null },
            alerts.snoozedUntil,
            startAt.takeIf { alerts.startedAt == null },
            warningAt(zone),
            nudgeAt(now, zone),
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
    /** When the reminder was last shown before its deadline, also again after "Later". Nudges count from here. */
    val shownAt: Instant? = null,
    val warnedAt: Instant? = null,
)

fun AlertState.after(alert: Alert, now: Instant) = when (alert) {
    Alert.Start -> copy(startedAt = startedAt ?: now, shownAt = now, snoozedUntil = null)
    Alert.Nudge -> copy(shownAt = now)
    Alert.Warning -> copy(warnedAt = now, shownAt = now, snoozedUntil = null)
    Alert.Deadline, Alert.Ring -> copy(deadlineAlertedAt = deadlineAlertedAt ?: now, snoozedUntil = null)
}

/** Returns the title to store, or null when there is nothing to save. */
fun normalizeTitle(input: String): String? =
    input.trim().take(MAX_TITLE_LENGTH).trim().ifEmpty { null }
