package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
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
}
