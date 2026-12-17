package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
) {
    private val mutex = Mutex()

    suspend fun refresh() = mutex.withLock { alertAndPlan() }

    suspend fun save(reminder: Reminder) = change(reminder.id) {
        val previous = repository.find(reminder.id)
        val rescheduled = previous == null ||
            previous.copy(title = reminder.title, notes = reminder.notes, alerts = reminder.alerts) != reminder
        val now = clock.now()
        // Someone who saves a reminder that starts right away doesn't need to be told about it.
        val startsNow = reminder.place == null && reminder.notBefore != null && reminder.notBefore <= now
        val alerts = if (rescheduled) AlertState(startedAt = now.takeIf { startsNow }) else previous.alerts
        repository.save(reminder.copy(alerts = alerts))
    }

    suspend fun setDone(id: String, done: Boolean) = change(id) {
        val reminder = repository.find(id) ?: return@change
        val now = clock.now()
        // Taking back "done" after the deadline must not make the phone ring on the spot.
        if (!done && reminder.deadline != null && reminder.deadline <= now) {
            repository.setAlerts(id, reminder.alerts.after(Alert.Deadline, now))
        }
        repository.setDone(id, done)
    }

    suspend fun delete(id: String) = change(id) { repository.delete(id) }

    suspend fun snooze(id: String, duration: Duration) = change(id) {
        repository.find(id)?.let {
            repository.setAlerts(id, it.alerts.copy(snoozedUntil = clock.now() + duration))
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
        checkTrips()
        val now = clock.now()
        repository.open().forEach { reminder -> reminder.dueAlert(now)?.let { alert(reminder, it, now) } }

        val open = repository.open()
        val next = open.mapNotNull { reminder -> reminder.nextWakeUp(now)?.let { it to reminder } }.minByOrNull { it.first }
        platform.wakeUpAt(next?.first, rings = next?.let { (time, reminder) -> reminder.dueAlert(time) } == Alert.Ring)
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
