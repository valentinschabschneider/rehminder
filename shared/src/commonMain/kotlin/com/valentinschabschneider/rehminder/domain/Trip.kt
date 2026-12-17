package com.valentinschabschneider.rehminder.domain

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

enum class TravelMode { Drive, Transit, Bicycle, Walk }

/** Extra time to arrive a bit early, unless the user picks another. */
val DEFAULT_TRIP_BUFFER = 5.minutes
const val MAX_TRIP_BUFFER_MINUTES = 120

/** How long before the leave time the "get ready" notification comes. */
val GET_READY_BEFORE = 10.minutes

/** The leave time while the travel time is still unknown, for example without network. */
val UNKNOWN_TRAVEL_TIME = 1.hours

/** When the travel time is looked up again, counted back from the leave time. */
val TRIP_CHECKS_BEFORE = listOf(2.hours, 1.hours, 30.minutes, 15.minutes)

/** "Be at the reminder's place by [arriveBy]". The place is the reminder's place. */
data class Trip(
    val arriveBy: Instant,
    val mode: TravelMode,
    val buffer: Duration = DEFAULT_TRIP_BUFFER,
) {
    /** When the user wants to be there, the buffer included. */
    val arriveTarget get() = arriveBy - buffer

    /** The latest estimate, or a guess while there is none. */
    fun leaveAt(estimate: Instant?) = estimate ?: (arriveTarget - UNKNOWN_TRAVEL_TIME)

    /**
     * When to look up the travel time again. Right away when it was never tried, then at the [TRIP_CHECKS_BEFORE]
     * points. A check that is missed, for example while the phone was off, happens as soon as possible.
     */
    fun nextCheck(estimate: Instant?, checkedAt: Instant?): Instant? {
        if (checkedAt == null) return Instant.DISTANT_PAST
        val leave = leaveAt(estimate)
        return TRIP_CHECKS_BEFORE.map { leave - it }.filter { it > checkedAt }.minOrNull()
            ?.takeIf { checkedAt < leave }
    }
}

/** What a phone found out about a trip. */
sealed interface TripCheck {
    data class LeaveAt(val time: Instant) : TripCheck

    /** The phone is at the place already, so there is nothing to remind about. */
    data object AlreadyThere : TripCheck

    /** No location or no route. The previous estimate stays. */
    data object Unknown : TripCheck
}

/** Looks up how long the way takes. Every platform and service does this in its own way. */
interface TravelTimes {
    /** The latest time to leave [from] to be at [to] by [Trip.arriveTarget]. Null when no route was found. */
    suspend fun leaveAt(from: GeoPoint, to: GeoPoint, trip: Trip, now: Instant, previous: Instant?): Instant?
}

/** Works out when to leave, from wherever the phone is now. */
class TripPlanner(
    private val travelTimes: TravelTimes,
    private val location: suspend () -> GeoPoint?,
) {
    suspend fun check(reminder: Reminder, now: Instant): TripCheck {
        val trip = reminder.trip ?: return TripCheck.Unknown
        val place = reminder.place ?: return TripCheck.Unknown
        val here = location() ?: return TripCheck.Unknown
        if (here.distanceTo(place.location) <= place.radiusM) return TripCheck.AlreadyThere
        val leave = travelTimes.leaveAt(here, place.location, trip, now, reminder.alerts.leaveAt)
        return leave?.let(TripCheck::LeaveAt) ?: TripCheck.Unknown
    }
}

/** Straight-line distance in meters. */
fun GeoPoint.distanceTo(other: GeoPoint): Double {
    fun Double.rad() = this * PI / 180
    val dLat = (other.latitude - latitude).rad()
    val dLng = (other.longitude - longitude).rad()
    val a = sin(dLat / 2).let { it * it } +
        cos(latitude.rad()) * cos(other.latitude.rad()) * sin(dLng / 2).let { it * it }
    return 2 * EARTH_RADIUS_M * asin(sqrt(a))
}

private const val EARTH_RADIUS_M = 6_371_000.0
