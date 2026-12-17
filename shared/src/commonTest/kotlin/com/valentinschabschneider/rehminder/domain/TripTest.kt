package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.travel.parseLeaveAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class TripTest {
    private val nine = Instant.parse("2026-12-18T08:00:00Z")
    private val trip = Trip(arriveBy = nine, mode = TravelMode.Transit)

    @Test
    fun withoutEstimateLeavesAnHourBeforeTheTarget() {
        assertEquals(nine - 5.minutes - 1.hours, trip.leaveAt(null))
    }

    @Test
    fun firstCheckIsRightAway() {
        assertEquals(Instant.DISTANT_PAST, trip.nextCheck(estimate = null, checkedAt = null))
    }

    @Test
    fun checksCountBackFromTheLeaveTime() {
        val leave = nine - 50.minutes
        val savedDayBefore = nine - 1.hours * 20
        assertEquals(leave - 2.hours, trip.nextCheck(leave, checkedAt = savedDayBefore))
        assertEquals(leave - 1.hours, trip.nextCheck(leave, checkedAt = leave - 2.hours))
        assertEquals(leave - 15.minutes, trip.nextCheck(leave, checkedAt = leave - 30.minutes))
        assertNull(trip.nextCheck(leave, checkedAt = leave - 15.minutes))
    }

    @Test
    fun missedCheckIsCaughtUp() {
        val leave = nine - 50.minutes
        // Last checked a day before: the 2 hour check is in the past by now, so the alarm goes off right away.
        val next = trip.nextCheck(leave, checkedAt = nine - 1.hours * 20)!!
        assertTrue(next < leave - 40.minutes)
    }

    @Test
    fun transitLeavesBeforeTheWalkToTheFirstStop() {
        val body = """
            {"routes":[{"legs":[{"steps":[
              {"staticDuration":"420s","travelMode":"WALK"},
              {"staticDuration":"1440s","travelMode":"TRANSIT",
               "transitDetails":{"stopDetails":{"departureTime":"2026-12-18T07:06:00Z"}}},
              {"staticDuration":"369s","travelMode":"WALK"}
            ]}],"duration":"2229s"}]}
        """.trimIndent()
        assertEquals(Instant.parse("2026-12-18T06:59:00Z"), parseLeaveAt(body, trip))
    }

    @Test
    fun carLeavesTheTravelTimeBeforeTheTarget() {
        val car = trip.copy(mode = TravelMode.Drive)
        val body = """{"routes":[{"duration":"2765s"}]}"""
        assertEquals(car.arriveTarget - 2765.seconds, parseLeaveAt(body, car))
    }

    @Test
    fun noRouteIsNull() {
        assertNull(parseLeaveAt("{}", trip))
        assertNull(parseLeaveAt("not json", trip))
    }

    @Test
    fun distanceIsRoughlyRight() {
        val linz = GeoPoint(48.2905, 14.2915)
        val amstetten = GeoPoint(48.1218, 14.8723)
        assertTrue(linz.distanceTo(amstetten) in 45_000.0..50_000.0)
    }
}
