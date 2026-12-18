package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class TripEngineTest {
    private val nine = Instant.parse("2026-12-18T08:00:00Z")
    private val leave = nine - 50.minutes
    private val evening = nine - 12.hours

    private val clock = FakeClock(evening)
    private val phone = FakePhone()
    private val repository = ReminderRepository(FakeDao(), clock)
    private val travel = FakeTravelTimes(leave)
    private val linz = GeoPoint(48.2905, 14.2915)
    private var here: GeoPoint? = linz
    private val engine = ReminderEngine(repository, phone, clock, TripPlanner(travel) { here })

    /** Never answers until [answer] is completed. */
    private inner class HangingTravelTimes : TravelTimes {
        val answer = CompletableDeferred<Instant?>()
        var lookups = 0

        override suspend fun leaveAt(from: GeoPoint, to: GeoPoint, trip: Trip, now: Instant, previous: Instant?): Instant? {
            lookups++
            return answer.await()
        }
    }

    private val hanging = HangingTravelTimes()
    private val waitingEngine = ReminderEngine(repository, phone, clock, TripPlanner(hanging) { here })
    private val amstetten = Place("amstetten", "Amstetten", GeoPoint(48.1218, 14.8723))

    private val trip = Reminder("trip", "Be in Amstetten", place = amstetten, trip = Trip(nine, TravelMode.Transit))

    private suspend fun at(time: Instant) {
        clock.time = time
        engine.refresh()
    }

    @Test
    fun getsReadyThenRingsAtTheLeaveTime() = runTest {
        engine.save(trip)
        assertEquals(1, travel.lookups, "Looked up when saved")
        assertEquals(leave - 2.hours, phone.wakeUp, "Next check two hours before leaving")
        assertFalse(phone.wakeUpRings)

        at(leave - 2.hours)
        at(leave - 1.hours)
        at(leave - 30.minutes)
        at(leave - 15.minutes)
        assertEquals(5, travel.lookups)
        assertEquals(leave - 10.minutes, phone.wakeUp)
        assertEquals(emptyList(), phone.shown)

        at(leave - 10.minutes)
        assertEquals(listOf(Alert.Start), phone.shown)
        assertEquals(leave, phone.wakeUp)
        assertTrue(phone.wakeUpRings)

        at(leave)
        assertEquals(listOf(Alert.Start, Alert.Ring), phone.shown)
        assertEquals(5, travel.lookups, "No checks after leaving")
    }

    @Test
    fun laterTrafficMovesTheLeaveTimeEarlier() = runTest {
        engine.save(trip)
        travel.leaveAt = leave - 20.minutes
        at(leave - 30.minutes)
        // The new leave time is already in less than 10 minutes, so "get ready" comes right away.
        assertEquals(listOf(Alert.Start), phone.shown)
        assertEquals(leave - 20.minutes, phone.wakeUp)
    }

    @Test
    fun withoutRouteLeavesAnHourEarly() = runTest {
        travel.leaveAt = null
        engine.save(trip)
        val guess = nine - 5.minutes - 1.hours
        assertEquals(guess - 2.hours, phone.wakeUp)
        at(guess - 10.minutes)
        at(guess)
        assertEquals(listOf(Alert.Start, Alert.Ring), phone.shown)
    }

    @Test
    fun staysQuietWhenAlreadyThere() = runTest {
        engine.save(trip)
        here = amstetten.location
        at(leave - 15.minutes)
        at(leave)
        assertEquals(emptyList(), phone.shown)
    }

    @Test
    fun tripIsNotAWatchedPlace() = runTest {
        engine.save(trip)
        assertEquals(emptyList(), phone.watched)
    }

    @Test
    fun nextTripTravelsLikeTheLastOne() = runTest {
        assertEquals(TravelMode.Transit, repository.usualTravelMode())
        engine.save(trip.copy(trip = trip.trip!!.copy(mode = TravelMode.Drive)))
        assertEquals(TravelMode.Drive, repository.usualTravelMode())
    }

    @Test
    fun ringsAndTakesDoneWhileALookupHangs() = runTest {
        val milk = Reminder("milk", "Milk", deadline = evening + 1.minutes, nag = Nag.Off)
        waitingEngine.save(milk)
        val saving = launch { waitingEngine.save(trip) }
        runCurrent()
        assertEquals(1, hanging.lookups)
        assertTrue(saving.isActive, "Returns only when the lookup is finished")
        assertEquals(evening + 1.minutes, phone.wakeUp, "The next wake-up is already set")

        clock.time = evening + 1.minutes
        waitingEngine.refresh()
        assertEquals(listOf(Alert.Ring), phone.shown)
        waitingEngine.snooze("milk", 10.minutes)
        waitingEngine.setDone("milk", true)
        assertTrue(repository.find("milk")!!.isDone)
        assertEquals(1, hanging.lookups, "Not looked up twice")

        hanging.answer.complete(leave)
        saving.join()
        assertEquals(leave, repository.find("trip")!!.alerts.leaveAt)
        assertEquals(leave - 2.hours, phone.wakeUp)
    }

    @Test
    fun aLateAnswerForAnotherTripIsDropped() = runTest {
        val saving = launch { waitingEngine.save(trip) }
        runCurrent()
        repository.save(repository.find("trip")!!.copy(trip = trip.trip!!.copy(arriveBy = nine + 5.hours)))
        hanging.answer.complete(leave)
        saving.join()
        assertNull(repository.find("trip")!!.alerts.leaveAt)
    }

    @Test
    fun aCancelledLookupIsDueAgain() = runTest {
        val saving = launch { waitingEngine.save(trip) }
        runCurrent()
        assertEquals(evening, repository.find("trip")!!.alerts.tripCheckedAt, "Claimed before the lookup")
        saving.cancel()
        saving.join()
        assertEquals(evening, phone.wakeUp)
        engine.refresh()
        assertEquals(leave, repository.find("trip")!!.alerts.leaveAt)
    }

    @Test
    fun watchingPlacesDoesNotHoldUpARing() = runTest {
        val stuck = CompletableDeferred<Unit>()
        val slowPhone = object : AlertPlatform by phone {
            override suspend fun watchPlaces(reminders: List<Reminder>) = stuck.await()
        }
        val engine = ReminderEngine(repository, slowPhone, clock)
        val jobs = mutableListOf(launch { engine.save(Reminder("milk", "Milk", deadline = evening + 1.minutes, nag = Nag.Off)) })
        runCurrent()
        clock.time = evening + 1.minutes
        jobs += launch { engine.refresh() }
        runCurrent()
        assertEquals(listOf(Alert.Ring), phone.shown)
        stuck.complete(Unit)
        jobs.forEach { it.join() }
    }
}
