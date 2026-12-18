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

/** Every month has the days before these, so only these have to be remembered. */
private val LATE_DAYS = 29..31

/** How a reminder comes back. Weekly on [weekdays], or on the weekday of its date when there are none. */
data class Repeat(
    val frequency: Frequency,
    val weekdays: Set<DayOfWeek> = emptySet(),
    /** Monthly or yearly on the 29th to 31st: the day to go back to after a shorter month. Else null. */
    val dayOfMonth: Int? = null,
) {
    /** The date of the [k]th next time after the one on [date]. */
    internal fun next(date: LocalDate, k: Int): LocalDate = when (frequency) {
        Frequency.Daily -> date.plus(DatePeriod(days = k))
        Frequency.Weekly -> if (weekdays.isEmpty()) {
            date.plus(DatePeriod(days = 7 * k))
        } else {
            var next = date
            repeat(k) {
                do next = next.plus(DatePeriod(days = 1)) while (next.dayOfWeek !in weekdays)
            }
            next
        }
        Frequency.Monthly -> date.plus(DatePeriod(months = k)).onDay(countedFrom(date).dayOfMonth)
        Frequency.Yearly -> date.plus(DatePeriod(years = k)).onDay(countedFrom(date).dayOfMonth)
    }

    /** Remembers the day of [date] if shorter months would lose it. Keeps the day that [date] was cut short from. */
    internal fun countedFrom(date: LocalDate): Repeat {
        if (frequency != Frequency.Monthly && frequency != Frequency.Yearly) return copy(dayOfMonth = null)
        if (dayOfMonth != null && date.onDay(dayOfMonth) == date) return this
        return copy(dayOfMonth = date.day.takeIf { it in LATE_DAYS })
    }

    /** As stored, such as "weekly:TUESDAY,FRIDAY" or "monthly:31". */
    val storedName: String
        get() = frequency.name.lowercase() + when {
            weekdays.isNotEmpty() -> weekdays.sorted().joinToString(",", prefix = ":") { it.name }
            dayOfMonth != null -> ":$dayOfMonth"
            else -> ""
        }

    companion object {
        fun parse(stored: String?): Repeat? {
            if (stored.isNullOrBlank()) return null
            val (name, suffix) = stored.split(':', limit = 2).let { it[0] to it.getOrNull(1) }
            val frequency = Frequency.entries.find { it.name.lowercase() == name } ?: return null
            if (frequency == Frequency.Monthly || frequency == Frequency.Yearly) {
                return Repeat(frequency, dayOfMonth = suffix?.toIntOrNull()?.takeIf { it in LATE_DAYS })
            }
            val weekdays = suffix?.split(',')?.mapNotNull { day -> DayOfWeek.entries.find { it.name == day } }?.toSet()
            return Repeat(frequency, weekdays.orEmpty())
        }
    }
}

/** The same month on [day], or on its last day when it is shorter. Null keeps the date. */
private fun LocalDate.onDay(day: Int?): LocalDate {
    if (day == null) return this
    val first = LocalDate(year, month, 1)
    val last = first.plus(DatePeriod(months = 1, days = -1))
    return first.plus(DatePeriod(days = minOf(day, last.day) - 1))
}

/** The time that the next times are counted from. A repeating reminder needs one. */
val Reminder.repeatAnchor: Instant? get() = deadline ?: trip?.arriveBy ?: notBefore

/** Moves the date but keeps the clock time, also across a change to or from summer time. */
private fun Instant.onDate(zone: TimeZone, move: (LocalDate) -> LocalDate): Instant {
    val local = toLocalDateTime(zone)
    return move(local.date).atTime(local.time).toInstant(zone)
}

/** The same reminder, [k] times later, as new: nothing done and nothing alerted yet. */
private fun Reminder.later(repeat: Repeat, anchor: Instant, k: Int, zone: TimeZone): Reminder {
    val date = anchor.toLocalDateTime(zone).date
    val next = repeat.next(date, k)
    val days = DatePeriod(days = date.daysUntil(next))
    // Every time keeps its distance to the anchor. Only yearly ones keep their own date, also across a leap day.
    fun move(own: LocalDate) =
        if (repeat.frequency == Frequency.Yearly && own != date) own.plus(DatePeriod(years = k)) else own.plus(days)
    return copy(
        notBefore = notBefore?.onDate(zone, ::move),
        deadline = deadline?.onDate(zone, ::move),
        trip = trip?.let { it.copy(arriveBy = it.arriveBy.onDate(zone, ::move)) },
        occasion = occasion?.let { it.copy(date = move(it.date)) },
        completedAt = null,
        alerts = AlertState(),
        repeat = repeat.countedFrom(date),
        timeZone = zone.id,
    ).startingBeforeDeadline(this)
}

/** A short February or a change to summer time can put the start after the deadline. Then it keeps its distance. */
private fun Reminder.startingBeforeDeadline(before: Reminder): Reminder {
    if (notBefore == null || deadline == null || notBefore < deadline) return this
    if (before.notBefore == null || before.deadline == null) return this
    return copy(notBefore = deadline - (before.deadline - before.notBefore))
}

/**
 * Moves the times of a repeating reminder so that they show the same clock time in [zone] as where they were set:
 * "daily at 7" is at 7 wherever the user is. What was already alerted stays. Returns this when nothing has to move.
 */
internal fun Reminder.inZone(zone: TimeZone): Reminder {
    val stored = timeZone
    if (repeat == null || stored == null || stored == zone.id) return this
    // Another phone may know a zone that this one doesn't.
    val from = runCatching { TimeZone.of(stored) }.getOrNull() ?: return this
    fun Instant.moved() = toLocalDateTime(from).toInstant(zone)
    return copy(
        notBefore = notBefore?.moved(),
        deadline = deadline?.moved(),
        trip = trip?.let { it.copy(arriveBy = it.arriveBy.moved()) },
        alerts = alerts.copy(leaveAt = null, tripCheckedAt = null),
        timeZone = zone.id,
    ).startingBeforeDeadline(this)
}

/** As the user saves it: the next times count from the date and the clock times chosen now, in [zone]. */
internal fun Reminder.withRepeatSet(previous: Reminder?, zone: TimeZone): Reminder {
    val date = repeatAnchor?.toLocalDateTime(zone)?.date
    if (repeat == null || date == null) return copy(timeZone = null)
    // A date that was cut short, such as 28 Feb for the 31st, only counts as chosen once the user picks another one.
    val sameDate = previous?.repeat?.frequency == repeat.frequency &&
        previous.repeatAnchor?.toLocalDateTime(zone)?.date == date
    val day = if (sameDate) previous.repeat.dayOfMonth else null
    return copy(repeat = repeat.copy(dayOfMonth = day).countedFrom(date), timeZone = zone.id)
}

/** The first next time that is after [after], or null when it doesn't repeat. */
fun Reminder.nextTime(after: Instant, zone: TimeZone): Reminder? {
    val current = inZone(zone)
    val repeat = current.repeat ?: return null
    val anchor = current.repeatAnchor ?: return null
    // Ten years of days is far more than any reminder skips.
    for (k in 1..3660) {
        val next = current.later(repeat, anchor, k, zone)
        if (next.repeatAnchor!! > after) return next
    }
    return null
}

/** When this time begins: at its start time, or else on the morning of its day. */
fun Reminder.beginsAt(zone: TimeZone): Instant? =
    notBefore ?: repeatAnchor?.toLocalDateTime(zone)?.date?.atStartOfDayIn(zone)

/**
 * The time that is due now, with its clock times in [zone]. A time that wasn't done moves on once the next one
 * begins, so missed ones don't pile up. Null when it stays as it is.
 */
fun Reminder.catchUp(now: Instant, zone: TimeZone): Reminder? {
    if (repeat == null || isDone) return null
    var current = inZone(zone)
    while (true) {
        val next = current.nextTime(current.repeatAnchor ?: return null, zone) ?: break
        if (next.beginsAt(zone)!! > now) break
        current = next
    }
    return current.takeIf { it !== this }
}

/** When [catchUp] will move on next. */
fun Reminder.nextCatchUp(zone: TimeZone): Instant? {
    val anchor = inZone(zone).repeatAnchor
    return if (isDone || anchor == null) null else nextTime(anchor, zone)?.beginsAt(zone)
}
