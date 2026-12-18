package com.valentinschabschneider.rehminder.domain

import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

enum class Frequency { Daily, Weekly, Monthly, Yearly }

/** How a reminder comes back. Weekly on [weekdays], or on the weekday of its date when there are none. */
data class Repeat(val frequency: Frequency, val weekdays: Set<DayOfWeek> = emptySet()) {
    /** How far the [k]th next time is from a time on [date]. */
    internal fun shift(date: LocalDate, k: Int): DatePeriod = when (frequency) {
        Frequency.Daily -> DatePeriod(days = k)
        Frequency.Weekly -> if (weekdays.isEmpty()) {
            DatePeriod(days = 7 * k)
        } else {
            var next = date
            repeat(k) {
                do next = next.plus(DatePeriod(days = 1)) while (next.dayOfWeek !in weekdays)
            }
            DatePeriod(days = date.daysUntil(next))
        }
        Frequency.Monthly -> DatePeriod(months = k)
        Frequency.Yearly -> DatePeriod(years = k)
    }

    /** As stored, such as "weekly:TUESDAY,FRIDAY". */
    val storedName: String
        get() = frequency.name.lowercase() +
            if (weekdays.isEmpty()) "" else weekdays.sorted().joinToString(",", prefix = ":") { it.name }

    companion object {
        fun parse(stored: String?): Repeat? {
            if (stored.isNullOrBlank()) return null
            val (name, days) = stored.split(':', limit = 2).let { it[0] to it.getOrNull(1) }
            val frequency = Frequency.entries.find { it.name.lowercase() == name } ?: return null
            val weekdays = days?.split(',')?.mapNotNull { day -> DayOfWeek.entries.find { it.name == day } }?.toSet()
            return Repeat(frequency, weekdays.orEmpty())
        }
    }
}

/** The time that the next times are counted from. A repeating reminder needs one. */
val Reminder.repeatAnchor: Instant? get() = deadline ?: trip?.arriveBy ?: notBefore

private fun Instant.shifted(period: DatePeriod, zone: TimeZone): Instant {
    // On the same clock time, also across a change to or from summer time.
    val local = toLocalDateTime(zone)
    return local.date.plus(period).atTime(local.time).toInstant(zone)
}

/** The same reminder, [k] times later, as new: nothing done and nothing alerted yet. */
private fun Reminder.later(repeat: Repeat, anchor: Instant, k: Int, zone: TimeZone): Reminder {
    val period = repeat.shift(anchor.toLocalDateTime(zone).date, k)
    return copy(
        notBefore = notBefore?.shifted(period, zone),
        deadline = deadline?.shifted(period, zone),
        trip = trip?.let { it.copy(arriveBy = it.arriveBy.shifted(period, zone)) },
        occasion = occasion?.let { it.copy(date = it.date.plus(period)) },
        completedAt = null,
        alerts = AlertState(),
    )
}

/** The first next time that is after [after], or null when it doesn't repeat. */
fun Reminder.nextTime(after: Instant, zone: TimeZone): Reminder? {
    val repeat = repeat ?: return null
    val anchor = repeatAnchor ?: return null
    // Ten years of days is far more than any reminder skips.
    for (k in 1..3660) {
        val next = later(repeat, anchor, k, zone)
        if (next.repeatAnchor!! > after) return next
    }
    return null
}

/** When this time begins: at its start time, or else on the morning of its day. */
fun Reminder.beginsAt(zone: TimeZone): Instant? =
    notBefore ?: repeatAnchor?.toLocalDateTime(zone)?.date?.atStartOfDayIn(zone)

/**
 * The time that is due now. A time that wasn't done moves on once the next one begins, so missed ones don't
 * pile up. Null when it stays as it is.
 */
fun Reminder.catchUp(now: Instant, zone: TimeZone): Reminder? {
    if (repeat == null || isDone) return null
    var current = this
    while (true) {
        val next = current.nextTime(current.repeatAnchor ?: return null, zone) ?: break
        if (next.beginsAt(zone)!! > now) break
        current = next
    }
    return current.takeIf { it !== this }
}

/** When [catchUp] will move on next. */
fun Reminder.nextCatchUp(zone: TimeZone): Instant? =
    if (isDone) null else repeatAnchor?.let { nextTime(it, zone) }?.beginsAt(zone)
