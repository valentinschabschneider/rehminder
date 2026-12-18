package com.valentinschabschneider.rehminder.ui

import androidx.compose.runtime.Composable
import com.valentinschabschneider.rehminder.domain.AnyStore
import com.valentinschabschneider.rehminder.domain.DeadlineAction
import com.valentinschabschneider.rehminder.domain.StoreType
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.TravelMode
import com.valentinschabschneider.rehminder.domain.Frequency
import com.valentinschabschneider.rehminder.domain.Repeat
import com.valentinschabschneider.rehminder.domain.repeatAnchor
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.moment_date
import rehminder.shared.generated.resources.moment_today
import rehminder.shared.generated.resources.moment_tomorrow
import rehminder.shared.generated.resources.reminder_again
import rehminder.shared.generated.resources.reminder_arrive
import rehminder.shared.generated.resources.reminder_from
import rehminder.shared.generated.resources.reminder_leave
import rehminder.shared.generated.resources.reminder_notifies
import rehminder.shared.generated.resources.reminder_rings
import rehminder.shared.generated.resources.reminder_trip
import rehminder.shared.generated.resources.reminder_trip_ride
import rehminder.shared.generated.resources.reminder_was_due
import rehminder.shared.generated.resources.start_rel_day
import rehminder.shared.generated.resources.start_rel_day_before
import rehminder.shared.generated.resources.start_rel_days
import rehminder.shared.generated.resources.start_rel_week
import rehminder.shared.generated.resources.start_rel_weeks
import rehminder.shared.generated.resources.start_rel_month
import rehminder.shared.generated.resources.due_rel_day
import rehminder.shared.generated.resources.due_rel_day_before
import rehminder.shared.generated.resources.due_rel_days
import rehminder.shared.generated.resources.due_rel_week
import rehminder.shared.generated.resources.due_rel_weeks
import rehminder.shared.generated.resources.repeat_daily
import rehminder.shared.generated.resources.repeat_monthly
import rehminder.shared.generated.resources.repeat_once
import rehminder.shared.generated.resources.repeat_weekly_on
import rehminder.shared.generated.resources.repeat_workdays
import rehminder.shared.generated.resources.repeat_yearly
import rehminder.shared.generated.resources.weekday_1
import rehminder.shared.generated.resources.weekday_2
import rehminder.shared.generated.resources.weekday_3
import rehminder.shared.generated.resources.weekday_4
import rehminder.shared.generated.resources.weekday_5
import rehminder.shared.generated.resources.weekday_6
import rehminder.shared.generated.resources.weekday_7
import rehminder.shared.generated.resources.weekday_short_1
import rehminder.shared.generated.resources.weekday_short_2
import rehminder.shared.generated.resources.weekday_short_3
import rehminder.shared.generated.resources.weekday_short_4
import rehminder.shared.generated.resources.weekday_short_5
import rehminder.shared.generated.resources.weekday_short_6
import rehminder.shared.generated.resources.weekday_short_7
import rehminder.shared.generated.resources.store_any_bakery
import rehminder.shared.generated.resources.store_any_chain
import rehminder.shared.generated.resources.store_any_drugstore
import rehminder.shared.generated.resources.store_any_gas_station
import rehminder.shared.generated.resources.store_any_hardware_store
import rehminder.shared.generated.resources.store_any_pharmacy
import rehminder.shared.generated.resources.store_any_supermarket

/** Such as "any BILLA" or "any supermarket", to stand in a sentence. */
@Composable
internal fun storeText(store: AnyStore): String = when (store.type) {
    null -> stringResource(Res.string.store_any_chain, store.query)
    StoreType.Supermarket -> stringResource(Res.string.store_any_supermarket)
    StoreType.Pharmacy -> stringResource(Res.string.store_any_pharmacy)
    StoreType.Drugstore -> stringResource(Res.string.store_any_drugstore)
    StoreType.Bakery -> stringResource(Res.string.store_any_bakery)
    StoreType.GasStation -> stringResource(Res.string.store_any_gas_station)
    StoreType.HardwareStore -> stringResource(Res.string.store_any_hardware_store)
}

/** The place's name, or which stores count. Null for a reminder without a place. */
@Composable
internal fun placeText(reminder: Reminder): String? =
    reminder.place?.name ?: reminder.anyStore?.let { storeText(it) }

/** Such as "today at 7:00 pm". Leaves out "today" when [short]. */
@Composable
internal fun momentText(time: Instant, now: Instant, short: Boolean = false): String {
    val device = LocalDevice.current
    val clock = device.formatTime(time)
    return when (daysBetween(now, time)) {
        0 -> if (short) clock else stringResource(Res.string.moment_today, clock)
        1 -> stringResource(Res.string.moment_tomorrow, clock)
        else -> stringResource(Res.string.moment_date, device.formatDate(time), clock)
    }
}

private fun daysBetween(from: Instant, to: Instant): Int {
    val zone = TimeZone.currentSystemDefault()
    return from.toLocalDateTime(zone).date.daysUntil(to.toLocalDateTime(zone).date)
}

/**
 * By car or bike you ride rather than go: German says "losfahren" there, but "losgehen" on foot and by public
 * transport, since you walk to the stop. Texts about leaving have a "_ride" version for these modes.
 */
internal val TravelMode.rides get() = this == TravelMode.Drive || this == TravelMode.Bicycle

internal val WORKDAYS = setOf(
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
)

private val WEEKDAYS = listOf(
    Res.string.weekday_1, Res.string.weekday_2, Res.string.weekday_3, Res.string.weekday_4,
    Res.string.weekday_5, Res.string.weekday_6, Res.string.weekday_7,
)
private val SHORT_WEEKDAYS = listOf(
    Res.string.weekday_short_1, Res.string.weekday_short_2, Res.string.weekday_short_3, Res.string.weekday_short_4,
    Res.string.weekday_short_5, Res.string.weekday_short_6, Res.string.weekday_short_7,
)

@Composable
internal fun weekdayName(day: DayOfWeek, short: Boolean = false) =
    stringResource((if (short) SHORT_WEEKDAYS else WEEKDAYS)[day.ordinal])

/** Such as "every Tuesday". A weekly repeat without days keeps the weekday of [date]. */
@Composable
internal fun repeatText(repeat: Repeat?, date: LocalDate): String = when (repeat?.frequency) {
    null -> stringResource(Res.string.repeat_once)
    Frequency.Daily -> stringResource(Res.string.repeat_daily)
    Frequency.Weekly -> when {
        repeat.weekdays == WORKDAYS -> stringResource(Res.string.repeat_workdays)
        repeat.weekdays.isEmpty() -> stringResource(Res.string.repeat_weekly_on, weekdayName(date.dayOfWeek))
        repeat.weekdays.size == 1 -> stringResource(Res.string.repeat_weekly_on, weekdayName(repeat.weekdays.first()))
        else -> {
            val days = repeat.weekdays.sorted().map { weekdayName(it, short = true) }
            stringResource(Res.string.repeat_weekly_on, days.joinToString(", "))
        }
    }
    Frequency.Monthly -> stringResource(Res.string.repeat_monthly)
    Frequency.Yearly -> stringResource(Res.string.repeat_yearly)
}

/** Such as "from 2 weeks before", for a start [days] before an occasion. */
@Composable
internal fun startBeforeText(days: Int): String = when {
    days == 0 -> stringResource(Res.string.start_rel_day)
    days == 1 -> stringResource(Res.string.start_rel_day_before)
    days == 7 -> stringResource(Res.string.start_rel_week)
    days in 28..31 -> stringResource(Res.string.start_rel_month)
    days % 7 == 0 -> stringResource(Res.string.start_rel_weeks, (days / 7).toString())
    else -> stringResource(Res.string.start_rel_days, days.toString())
}

/** Such as "by the day before", for a deadline [days] before an occasion. */
@Composable
internal fun dueBeforeText(days: Int): String = when {
    days == 0 -> stringResource(Res.string.due_rel_day)
    days == 1 -> stringResource(Res.string.due_rel_day_before)
    days == 7 -> stringResource(Res.string.due_rel_week)
    days % 7 == 0 -> stringResource(Res.string.due_rel_weeks, (days / 7).toString())
    else -> stringResource(Res.string.due_rel_days, days.toString())
}

/** Such as "3 Mar", the date of an occasion. */
@Composable
internal fun occasionDateText(date: LocalDate): String {
    val zone = TimeZone.currentSystemDefault()
    return LocalDevice.current.formatDay(date.atStartOfDayIn(zone))
}

/** The day of the reminder's time, which a weekly repeat keeps. */
internal fun Reminder.repeatDate(): LocalDate? =
    repeatAnchor?.toLocalDateTime(TimeZone.currentSystemDefault())?.date

/** Says in one line what the reminder is waiting for. Empty when it has no time and no place. */
@Composable
internal fun reminderSummary(reminder: Reminder, now: Instant): String {
    val parts = mutableListOf<String>()
    if (reminder.isSnoozed(now)) {
        parts += stringResource(Res.string.reminder_again, momentText(reminder.alerts.snoozedUntil!!, now))
    }
    val trip = reminder.trip
    if (trip != null && reminder.place != null) {
        val text = if (trip.mode.rides) Res.string.reminder_trip_ride else Res.string.reminder_trip
        parts += stringResource(text, momentText(trip.leaveAt(reminder.alerts.leaveAt), now), reminder.place.name)
        reminder.repeatDate()?.let { if (reminder.repeat != null) parts += repeatText(reminder.repeat, it) }
        return parts.joinToString(" · ")
    }
    val placeName = placeText(reminder)
    if (placeName != null && reminder.alerts.startedAt == null) {
        val text = when (reminder.placeTrigger) {
            PlaceTrigger.Arrive -> Res.string.reminder_arrive
            PlaceTrigger.Leave -> Res.string.reminder_leave
        }
        parts += stringResource(text, placeName)
    }
    if (reminder.notBefore != null && reminder.notBefore > now) {
        parts += stringResource(Res.string.reminder_from, momentText(reminder.notBefore, now))
    }
    if (reminder.deadline != null) {
        val text = when {
            reminder.deadline <= now -> Res.string.reminder_was_due
            reminder.deadlineAction == DeadlineAction.Ring -> Res.string.reminder_rings
            else -> Res.string.reminder_notifies
        }
        parts += stringResource(text, momentText(reminder.deadline, now))
    }
    val date = reminder.repeatDate()
    if (reminder.repeat != null && date != null) parts += repeatText(reminder.repeat, date)
    reminder.occasion?.let { parts += "${it.name} ${occasionDateText(it.date)}" }
    return parts.joinToString(" · ")
}
