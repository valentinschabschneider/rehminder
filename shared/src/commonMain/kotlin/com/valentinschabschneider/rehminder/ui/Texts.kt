package com.valentinschabschneider.rehminder.ui

import androidx.compose.runtime.Composable
import com.valentinschabschneider.rehminder.domain.DeadlineAction
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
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
import rehminder.shared.generated.resources.reminder_was_due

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

/** Says in one line what the reminder is waiting for. Empty when it has no time and no place. */
@Composable
internal fun reminderSummary(reminder: Reminder, now: Instant): String {
    val parts = mutableListOf<String>()
    if (reminder.isSnoozed(now)) {
        parts += stringResource(Res.string.reminder_again, momentText(reminder.alerts.snoozedUntil!!, now))
    }
    val trip = reminder.trip
    if (trip != null && reminder.place != null) {
        parts += stringResource(Res.string.reminder_trip, momentText(trip.leaveAt(reminder.alerts.leaveAt), now), reminder.place.name)
        return parts.joinToString(" · ")
    }
    if (reminder.place != null && reminder.alerts.startedAt == null) {
        val text = when (reminder.placeTrigger) {
            PlaceTrigger.Arrive -> Res.string.reminder_arrive
            PlaceTrigger.Leave -> Res.string.reminder_leave
        }
        parts += stringResource(text, reminder.place.name)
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
    return parts.joinToString(" · ")
}
