package com.valentinschabschneider.rehminder.domain

import kotlin.math.round
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

const val MAX_PLACE_NAME_LENGTH = 100

/** Smaller circles are unreliable, because phones only know their position to within about 100 m. */
const val DEFAULT_RADIUS_M = 150

/** Google allows keeping coordinates from its place search for 30 days, so they are fetched again before that. */
val PLACE_REFRESH_AFTER = 25.days

data class GeoPoint(val latitude: Double, val longitude: Double) {
    /** Rounded to about 1 km, which is enough to rank search results by distance. */
    fun roughly() = GeoPoint(round(latitude * 100) / 100, round(longitude * 100) / 100)
}

data class Place(
    val id: String,
    val name: String,
    val location: GeoPoint,
    val radiusM: Int = DEFAULT_RADIUS_M,
    /** Set for places from Google's search. Google allows keeping it forever, unlike the coordinates. */
    val googlePlaceId: String? = null,
    val address: String? = null,
    /** False for a place that only one reminder uses. It isn't offered again and goes away with its reminder. */
    val isSaved: Boolean = true,
    /** When the coordinates came from Google. */
    val locationFetchedAt: Instant? = null,
) {
    fun needsRefresh(now: Instant) =
        googlePlaceId != null && (locationFetchedAt == null || now - locationFetchedAt >= PLACE_REFRESH_AFTER)
}

/**
 * A Google Maps link that opens the store's own page, or null for a place without a Google place ID.
 * The address is the fallback query, because a personal name such as "Home" would find some other place.
 */
fun Place.googleMapsUrl(): String? {
    val placeId = googlePlaceId ?: return null
    val query = encodeQueryValue(address ?: name)
    return "https://www.google.com/maps/search/?api=1&query=$query&query_place_id=${encodeQueryValue(placeId)}"
}

private fun encodeQueryValue(value: String): String = buildString {
    for (byte in value.encodeToByteArray()) {
        val char = byte.toInt().toChar()
        if (byte >= 0 && (char.isLetterOrDigit() || char in "-._~")) {
            append(char)
        } else {
            append('%').append((byte.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0'))
        }
    }
}
