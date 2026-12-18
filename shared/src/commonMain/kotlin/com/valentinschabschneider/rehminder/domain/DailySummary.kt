package com.valentinschabschneider.rehminder.domain

import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** The optional morning notification: what the user can do today. */
data class DailySummary(
    /** Things to do now, and things without a time or place. */
    val doable: List<Reminder>,
    /** Things that only wait for the user to be at their place. */
    val atPlace: List<Reminder>,
)

val DEFAULT_DAILY_SUMMARY_TIME = LocalTime(8, 0)

/** Null when nothing is open, so that the phone stays quiet. Snoozed and later things are left out. */
fun List<Reminder>.dailySummary(now: Instant): DailySummary? {
    val agenda = toAgenda(now)
    val summary = DailySummary(
        doable = agenda.current + agenda.anytime,
        atPlace = agenda.waitingForPlace.filter { it.isWaitingForPlace(now) },
    )
    return summary.takeIf { it.doable.isNotEmpty() || it.atPlace.isNotEmpty() }
}

/** The next time the summary is due, today if [at] is still ahead, else tomorrow. */
fun nextDailySummary(at: LocalTime, now: Instant, zone: TimeZone): Instant {
    val today = now.toLocalDateTime(zone).date
    val todays = today.atTime(at).toInstant(zone)
    return if (todays > now) todays else today.plus(DatePeriod(days = 1)).atTime(at).toInstant(zone)
}
