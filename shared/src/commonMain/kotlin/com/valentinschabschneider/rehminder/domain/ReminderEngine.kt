package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone

/** How long "Later" and "Ring again" wait. */
val SNOOZE_LATER = 1.hours
val SNOOZE_RING = 10.minutes

/** The parts of alerting that every platform does in its own way. */
interface AlertPlatform {
    suspend fun show(reminder: Reminder, alert: Alert)
    fun hide(reminderId: String)

    /** Replaces the previous wake-up. [rings] is true when the phone has to ring at that moment. */
    fun wakeUpAt(time: Instant?, rings: Boolean)

    /** Replaces the watched places. Reaching one is reported to [ReminderEngine.onPlaceReached]. */
    suspend fun watchPlaces(reminders: List<Reminder>)
}

/**
 * Decides when to alert. Keeps no plan of its own: every change and every wake-up leads to [refresh],
 * which catches up with whatever is due. A restart or a missed wake-up therefore loses nothing.
 */
class ReminderEngine(
    private val repository: ReminderRepository,
    private val platform: AlertPlatform,
    private val clock: Clock = Clock.System,
    /** Works out when to leave for trips. Without it, trips use [UNKNOWN_TRAVEL_TIME]. */
    private val trips: TripPlanner? = null,
    /** Decides what counts as night, which can change while the app runs. */
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private val mutex = Mutex()

    suspend fun refresh() = mutex.withLock { alertAndPlan() }

    suspend fun save(reminder: Reminder) = change(reminder.id) {
        val previous = repository.find(reminder.id)
        val rescheduled = previous == null ||
            previous.copy(title = reminder.title, notes = reminder.notes, alerts = reminder.alerts) != reminder
        val now = clock.now()
        // Someone who saves a reminder that starts right away doesn't need to be told about it.
        val startsNow = !reminder.hasPlace && reminder.notBefore != null && reminder.notBefore <= now
        val alerts = if (rescheduled) fresh(reminder, now, startsNow) else previous.alerts
        repository.save(reminder.copy(alerts = alerts))
    }

    private fun fresh(reminder: Reminder, now: Instant, startsNow: Boolean): AlertState {
        val alerts = AlertState(startedAt = now.takeIf { startsNow }, shownAt = now.takeIf { startsNow })
        // A deadline that is already close was just chosen, so there's nothing to warn about.
        val warnsNow = reminder.copy(alerts = alerts).warningAt(zone())?.let { it <= now } == true
        return if (warnsNow) alerts.copy(warnedAt = now) else alerts
    }

    suspend fun setDone(id: String, done: Boolean) = change(id) {
        val reminder = repository.find(id) ?: return@change
        val now = clock.now()
        // A repeating reminder is never done for good: it moves on to its next time instead.
        val next = if (done) reminder.repeatAnchor?.let { reminder.nextTime(maxOf(it, now), zone()) } else null
        if (next != null) return@change repository.save(next)
        // Taking back "done" after the deadline must not make the phone ring on the spot.
        if (!done && reminder.deadline != null && reminder.deadline <= now) {
            repository.setAlerts(id, reminder.alerts.after(Alert.Deadline, now))
        }
        repository.setDone(id, done)
    }

    suspend fun delete(id: String) = change(id) { repository.delete(id) }

    suspend fun snooze(id: String, duration: Duration) = change(id) {
        repository.find(id)?.let {
            val now = clock.now()
            // "Later" never goes past the deadline: that one still has to come.
            val due = it.dueAt?.takeIf { due -> it.alerts.deadlineAlertedAt == null && due > now }
            val until = (now + duration).let { later -> if (due != null) minOf(later, due) else later }
            repository.setAlerts(id, it.alerts.copy(snoozedUntil = until))
        }
    }

    suspend fun onPlaceReached(reminderIds: List<String>, trigger: PlaceTrigger) = mutex.withLock {
        val now = clock.now()
        repository.open()
            .filter { it.id in reminderIds && it.placeTrigger == trigger && it.isWaitingForPlace(now) }
            .forEach { alert(it, Alert.Start, now) }
        alertAndPlan()
    }

    private suspend fun change(id: String, block: suspend () -> Unit) = mutex.withLock {
        block()
        platform.hide(id)
        alertAndPlan()
    }

    private suspend fun alertAndPlan() {
        val now = clock.now()
        val zone = zone()
        for (reminder in repository.open()) {
            val current = reminder.catchUp(now, zone) ?: continue
            platform.hide(reminder.id)
            repository.save(current)
        }
        checkTrips()
        repository.open().forEach { reminder -> reminder.dueAlert(now, zone)?.let { alert(reminder, it, now) } }

        val open = repository.open()
        val next = open.flatMap { reminder ->
            listOfNotNull(reminder.nextWakeUp(now, zone), reminder.nextCatchUp(zone)?.takeIf { it > now })
                .map { it to reminder }
        }.minByOrNull { it.first }
        platform.wakeUpAt(next?.first, rings = next?.let { (time, reminder) -> reminder.dueAlert(time, zone) } == Alert.Ring)
        platform.watchPlaces(open.filter { it.isWaitingForPlace(now) })
    }

    /** Looks up the travel time of every trip whose check is due. */
    private suspend fun checkTrips() {
        val planner = trips ?: return
        val now = clock.now()
        for (reminder in repository.open().filter { it.nextTripCheck()?.let { check -> check <= now } == true }) {
            val alerts = reminder.alerts.copy(tripCheckedAt = now)
            val updated = when (val result = planner.check(reminder, now)) {
                is TripCheck.LeaveAt -> alerts.copy(leaveAt = result.time)
                // Already there: nothing to remind about, so both alerts count as done without showing them.
                TripCheck.AlreadyThere -> alerts.after(Alert.Start, now).after(Alert.Ring, now)
                TripCheck.Unknown -> alerts
            }
            repository.setAlerts(reminder.id, updated)
        }
    }

    private suspend fun alert(reminder: Reminder, alert: Alert, now: Instant) {
        repository.setAlerts(reminder.id, reminder.alerts.after(alert, now))
        platform.show(reminder, alert)
    }
}
