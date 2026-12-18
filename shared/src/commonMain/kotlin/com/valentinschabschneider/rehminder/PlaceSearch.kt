package com.valentinschabschneider.rehminder

import com.valentinschabschneider.rehminder.domain.AnyStore
import com.valentinschabschneider.rehminder.domain.GeoPoint

/** Google's search for stores and addresses. */
interface PlaceSearch {
    /** False when the app was built without an API key. */
    val isAvailable: Boolean

    /** Google bills the suggestions and the chosen result of one session together. */
    fun newSession(): PlaceSearchSession

    /** The current coordinates and address of a place found earlier. Null when that didn't work. */
    suspend fun refresh(placeId: String): FoundPlace?

    /** The stores of a chain or type within [radiusM] of [center], closest first. Null when the search failed. */
    suspend fun nearby(store: AnyStore, center: GeoPoint, radiusM: Int): List<FoundPlace>? = null
}

interface PlaceSearchSession {
    /** Suggestions while typing, ranked by distance to [near] if given. Null when the search failed. */
    suspend fun suggest(query: String, near: GeoPoint?): List<Suggestion>?

    /** Ends the session. Null when that didn't work. */
    suspend fun choose(suggestion: Suggestion): FoundPlace?
}

data class Suggestion(val placeId: String, val name: String, val detail: String)

data class FoundPlace(val placeId: String, val name: String?, val address: String?, val location: GeoPoint)
