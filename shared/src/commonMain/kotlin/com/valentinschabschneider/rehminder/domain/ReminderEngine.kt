package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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

    /** Replaces the watched places. Reaching one is reported to [ReminderEngine.onPlaceReached]. Can take a while. */
    suspend fun watchPlaces(reminders: List<Reminder>)
}

/**
 * Decides when to alert. Keeps no plan of its own: every change and every wake-up leads to [refresh],
 * which catches up with whatever is due. A restart or a missed wake-up therefore loses nothing.
 *
 * Looking up the way or the stores nearby can take long, so nothing else ever waits for it: what is due is shown and
 * the next wake-up is set before. Every call still returns only when its lookups are finished.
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
    /** Held only for quick work. */
    private val mutex = Mutex()

    // One lookup of a kind at a time. Never taken while holding [mutex].
    private val tripLookups = Mutex()
    private val placeLookups = Mutex()

    suspend fun refresh() = lookUp(mutex.withLock { alertAndPlan() })

    suspend fun save(reminder: Reminder) = change(reminder.id) {
        val previous = repository.find(reminder.id)
        val saved = reminder.withRepeatSet(previous, zone())
        val rescheduled = previous == null || previous.copy(
            title = saved.title,
            notes = saved.notes,
            alerts = saved.alerts,
            // Reminders from before these were stored get them now, which changes no time.
            repeat = previous.repeat?.copy(dayOfMonth = saved.repeat?.dayOfMonth),
            timeZone = saved.timeZone,
        ) != saved
        val now = clock.now()
        // Someone who saves a reminder that starts right away doesn't need to be told about it.
        val startsNow = !saved.hasPlace && saved.notBefore != null && saved.notBefore <= now
        val alerts = if (rescheduled) fresh(saved, now, startsNow) else previous.alerts
        repository.save(saved.copy(alerts = alerts))
    }

    private fun fresh(reminder: Reminder, now: Instant, startsNow: Boolean): AlertState {
        val alerts = AlertState(startedAt = now.takeIf { startsNow }, shownAt = now.takeIf { startsNow })
        // A deadline that is already close was just chosen, so there's nothing to warn about.
        val warnsNow = reminder.copy(alerts = alerts).warningAt(zone())?.let { it <= now } == true
        return if (warnsNow) alerts.copy(warnedAt = now) else alerts
    }

    suspend fun setDone(id: String, done: Boolean) = change(id) {
        val zone = zone()
        val reminder = repository.find(id)?.inZone(zone) ?: return@change
        val now = clock.now()
        // A repeating reminder is never done for good: it moves on to its next time instead.
        val next = if (done) reminder.repeatAnchor?.let { reminder.nextTime(maxOf(it, now), zone) } else null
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

    suspend fun onPlaceReached(reminderIds: List<String>, trigger: PlaceTrigger) = lookUp(
        mutex.withLock {
            val now = clock.now()
            repository.open()
                .filter { it.id in reminderIds && it.placeTrigger == trigger && it.isWaitingForPlace(now) }
                .forEach { alert(it, Alert.Start, now) }
            alertAndPlan()
        },
    )

    private suspend fun change(id: String, block: suspend () -> Unit) = lookUp(
        mutex.withLock {
            block()
            platform.hide(id)
            alertAndPlan()
        },
    )

    /** Returns the trips to look up now. The caller has to do that with [lookUp], after letting go of [mutex]. */
    private suspend fun alertAndPlan(): List<Reminder> {
        val now = clock.now()
        val zone = zone()
        for (reminder in repository.open()) {
            val current = reminder.catchUp(now, zone) ?: continue
            // In another time zone it can still be the same time, whose notification stays.
            if (current.repeatAnchor != reminder.inZone(zone).repeatAnchor) platform.hide(reminder.id)
            repository.moveOn(current)
        }
        repository.open().forEach { reminder -> reminder.dueAlert(now, zone)?.let { alert(reminder, it, now) } }
        val toCheck = claimTripChecks(now)
        plan(now, zone)
        return toCheck
    }

    private suspend fun plan(now: Instant, zone: TimeZone) {
        val open = repository.open()
        val next = open.flatMap { reminder ->
            listOfNotNull(reminder.nextWakeUp(now, zone), reminder.nextCatchUp(zone)?.takeIf { it > now })
                .map { it to reminder }
        }.minByOrNull { it.first }
        platform.wakeUpAt(next?.first, rings = next?.let { (time, reminder) -> reminder.dueAlert(time, zone) } == Alert.Ring)
    }

    /**
     * The trips whose check is due, as they were before. They count as checked from now on, so that a lookup that
     * gets the app killed isn't tried again right away, over and over.
     */
    private suspend fun claimTripChecks(now: Instant): List<Reminder> {
        if (trips == null) return emptyList()
        val due = repository.open().filter { it.nextTripCheck()?.let { check -> check <= now } == true }
        due.forEach { repository.setAlerts(it.id, it.alerts.copy(tripCheckedAt = now)) }
        return due
    }

    /** The slow part of every change. Places and trips don't wait for each other. */
    private suspend fun lookUp(toCheck: List<Reminder>) = coroutineScope {
        launch { watchPlaces() }
        if (toCheck.isNotEmpty()) {
            checkTrips(toCheck)
            // A place may have started to matter in the meantime.
            watchPlaces()
        }
    }

    private suspend fun watchPlaces() = placeLookups.withLock {
        // Read only now, so that whoever comes last passes on the latest state.
        val now = clock.now()
        platform.watchPlaces(repository.open().filter { it.isWaitingForPlace(now) })
    }

    /** Looks up the travel times, then alerts and plans again with each result. */
    private suspend fun checkTrips(toCheck: List<Reminder>) {
        val planner = trips ?: return
        val waiting = ArrayDeque(toCheck)
        try {
            tripLookups.withLock {
                while (waiting.isNotEmpty()) {
                    val reminder = waiting.first()
                    if (sameTrip(reminder) != null) {
                        val result = planner.check(reminder, clock.now())
                        mutex.withLock {
                            apply(reminder, result)
                            waiting += alertAndPlan()
                        }
                    }
                    waiting.removeFirst()
                }
            }
        } catch (e: CancellationException) {
            // Such as when the app is closed while saving. The wake-up, which is due at once then, tries again.
            withContext(NonCancellable) { mutex.withLock { giveBack(waiting) } }
            throw e
        }
    }

    /** The stored reminder if it is still open and still goes to the same place at the same time. */
    private suspend fun sameTrip(checked: Reminder): Reminder? = repository.find(checked.id)?.takeIf {
        !it.isDone && it.trip == checked.trip && it.place?.id == checked.place?.id &&
            it.place?.location == checked.place?.location
    }

    private suspend fun apply(checked: Reminder, result: TripCheck) {
        val current = sameTrip(checked) ?: return
        val now = clock.now()
        when (result) {
            // Once it rang, a new leave time would only bring it back.
            is TripCheck.LeaveAt -> if (current.alerts.deadlineAlertedAt == null) {
                repository.setAlerts(current.id, current.alerts.copy(leaveAt = result.time))
            }
            // Nothing to remind about, so both alerts count as done without showing them.
            TripCheck.AlreadyThere -> {
                platform.hide(current.id)
                repository.setAlerts(current.id, current.alerts.after(Alert.Start, now).after(Alert.Ring, now))
            }
            TripCheck.Unknown -> Unit
        }
    }

    /** Makes the checks due again that [claimTripChecks] claimed but nobody did. */
    private suspend fun giveBack(unchecked: List<Reminder>) {
        for (checked in unchecked) {
            val current = sameTrip(checked) ?: continue
            repository.setAlerts(current.id, current.alerts.copy(tripCheckedAt = checked.alerts.tripCheckedAt))
        }
        plan(clock.now(), zone())
    }

    private suspend fun alert(reminder: Reminder, alert: Alert, now: Instant) {
        repository.setAlerts(reminder.id, reminder.alerts.after(alert, now))
        platform.show(reminder, alert)
    }
}
