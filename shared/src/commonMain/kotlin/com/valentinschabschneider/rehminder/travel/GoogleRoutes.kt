package com.valentinschabschneider.rehminder.travel

import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.TravelMode
import com.valentinschabschneider.rehminder.domain.TravelTimes
import com.valentinschabschneider.rehminder.domain.Trip
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val URL = "https://routes.googleapis.com/directions/v2:computeRoutes"

/** Only what is needed, because Google bills by the fields that are asked for. */
private const val FIELDS =
    "routes.duration,routes.legs.steps.travelMode,routes.legs.steps.staticDuration," +
        "routes.legs.steps.transitDetails.stopDetails.departureTime"

/** Traffic can't be looked up for the past, so a car trip starts at least this far in the future. */
private val EARLIEST_DEPARTURE = 1.minutes

/**
 * Google's Routes API. Public transport is planned backwards from the arrival time, so the walk to the first stop
 * is part of the result. Car trips use the traffic expected at the departure time.
 *
 * [headers] are what an app-restricted key needs, such as the Android package and signing certificate.
 */
class GoogleRoutes(
    private val apiKey: String,
    private val headers: Map<String, String> = emptyMap(),
    private val log: (String) -> Unit = {},
    private val client: HttpClient = HttpClient { install(HttpTimeout) { requestTimeoutMillis = 10_000 } },
) : TravelTimes {
    val isAvailable get() = apiKey.isNotBlank()

    override suspend fun leaveAt(from: GeoPoint, to: GeoPoint, trip: Trip, now: Instant, previous: Instant?): Instant? {
        if (!isAvailable) return null
        val request = request(from, to, trip, departure(trip, now, previous))
        val body = try {
            val response = client.post(URL) {
                contentType(ContentType.Application.Json)
                headers {
                    append("X-Goog-Api-Key", apiKey)
                    append("X-Goog-FieldMask", FIELDS)
                    this@GoogleRoutes.headers.forEach { (name, value) -> append(name, value) }
                }
                setBody(request.toString())
            }
            if (!response.status.isSuccess()) return null.also { log("Route lookup failed: ${response.status.value}") }
            response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only the type, because the message can contain the request with the user's location.
            return null.also { log("Route lookup failed: ${e::class.simpleName}") }
        }
        return parseLeaveAt(body, trip)
    }

    /** For car trips, the traffic of the earlier estimate's departure time, which gets better with every check. */
    private fun departure(trip: Trip, now: Instant, previous: Instant?): Instant {
        val guess = previous ?: trip.leaveAt(null)
        return maxOf(guess, now + EARLIEST_DEPARTURE)
    }

    private fun request(from: GeoPoint, to: GeoPoint, trip: Trip, departure: Instant) = buildJsonObject {
        putWaypoint("origin", from)
        putWaypoint("destination", to)
        put("travelMode", trip.mode.googleName)
        when (trip.mode) {
            TravelMode.Transit -> put("arrivalTime", trip.arriveTarget.toString())
            TravelMode.Drive -> {
                put("routingPreference", "TRAFFIC_AWARE")
                put("departureTime", departure.toString())
            }
            TravelMode.Bicycle, TravelMode.Walk -> Unit
        }
    }
}

private fun kotlinx.serialization.json.JsonObjectBuilder.putWaypoint(name: String, point: GeoPoint) =
    putJsonObject(name) {
        putJsonObject("location") {
            putJsonObject("latLng") {
                put("latitude", point.latitude)
                put("longitude", point.longitude)
            }
        }
    }

private val TravelMode.googleName
    get() = when (this) {
        TravelMode.Drive -> "DRIVE"
        TravelMode.Transit -> "TRANSIT"
        TravelMode.Bicycle -> "BICYCLE"
        TravelMode.Walk -> "WALK"
    }

private val json = Json { ignoreUnknownKeys = true }

/**
 * The latest time to leave. For public transport that is the first departure minus the walk to its stop,
 * otherwise the arrival target minus the travel time. Null when Google found no route.
 */
internal fun parseLeaveAt(body: String, trip: Trip): Instant? = try {
    val route = json.parseToJsonElement(body).jsonObject["routes"]?.jsonArray?.firstOrNull()?.jsonObject
    route?.let { transitLeaveAt(it) ?: it.string("duration")?.let(::parseDuration)?.let { d -> trip.arriveTarget - d } }
} catch (e: IllegalArgumentException) {
    null
}

private fun transitLeaveAt(route: JsonObject): Instant? {
    val steps = route["legs"]?.jsonArray.orEmpty().flatMap { it.jsonObject["steps"]?.jsonArray.orEmpty() }
    var walk = Duration.ZERO
    for (step in steps.map { it.jsonObject }) {
        val departure = (step["transitDetails"] as? JsonObject)
            ?.let { it["stopDetails"] as? JsonObject }
            ?.string("departureTime")
        if (step.string("travelMode") == "TRANSIT" && departure != null) return Instant.parse(departure) - walk
        walk += step.string("staticDuration")?.let(::parseDuration) ?: Duration.ZERO
    }
    return null
}

private fun JsonObject.string(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull

/** Google writes durations as seconds with an "s", such as "1847s". */
private fun parseDuration(value: String) = value.removeSuffix("s").toDouble().seconds

private fun JsonArray?.orEmpty() = this ?: JsonArray(emptyList())
