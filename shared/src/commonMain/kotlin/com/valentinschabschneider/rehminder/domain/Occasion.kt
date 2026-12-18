package com.valentinschabschneider.rehminder.domain

import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** A date to get ready for, such as a birthday. The reminder's start and deadline come before it. */
data class Occasion(val name: String, val date: LocalDate)

/** How long before the date the reminder starts. */
enum class LeadTime(val days: Int) { OneWeek(7), TwoWeeks(14), OneMonth(30) }

/** By when it has to be done. */
enum class DueBefore(val days: Int) { DayBefore(1), OnTheDay(0) }

/** On these days, the start in the morning and the deadline in the late afternoon, while shops are still open. */
private val START_TIME = LocalTime(9, 0)
private val DUE_TIME = LocalTime(18, 0)

/** The start and deadline for [occasion]. A start that has already passed means it can start right away. */
fun Reminder.preparingFor(
    occasion: Occasion,
    lead: LeadTime,
    due: DueBefore,
    yearly: Boolean,
    zone: TimeZone,
): Reminder = copy(
    occasion = occasion,
    notBefore = occasion.date.minus(DatePeriod(days = lead.days)).atTime(START_TIME).toInstant(zone),
    deadline = occasion.date.minus(DatePeriod(days = due.days)).atTime(DUE_TIME).toInstant(zone),
    repeat = if (yearly) Repeat(Frequency.Yearly) else null,
    trip = null,
)

/** How many days [time] is before the date, or null when it's after it. */
fun Occasion.daysBefore(time: Instant, zone: TimeZone): Int? =
    time.toLocalDateTime(zone).date.daysUntil(date).takeIf { it >= 0 }

/** The next time [month]/[day] comes, today included. 29 February falls on 28 February in other years. */
fun nextDate(month: Int, day: Int, today: LocalDate): LocalDate {
    fun inYear(year: Int) = runCatching { LocalDate(year, month, day) }.getOrElse { LocalDate(year, month, day - 1) }
    val thisYear = inYear(today.year)
    return if (thisYear >= today) thisYear else inYear(today.year + 1)
}
