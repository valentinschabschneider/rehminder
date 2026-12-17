package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.PlaceSearch
import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.time.Clock

/** Fetches the coordinates of places from Google's search again before Google's 30 days are over. */
class PlaceRefresher(
    private val repository: ReminderRepository,
    private val search: PlaceSearch,
    private val engine: ReminderEngine,
    private val clock: Clock = Clock.System,
) {
    /** Returns false when a place couldn't be refreshed, so that it is tried again later. */
    suspend fun refresh(): Boolean {
        val now = clock.now()
        var allRefreshed = true
        var moved = false
        for (place in repository.placesToRefresh(now)) {
            val found = search.refresh(place.googlePlaceId!!)
            if (found == null) {
                allRefreshed = false
                continue
            }
            repository.setLocation(place.id, found, fetchedAt = now)
            moved = moved || found.location != place.location
        }
        // The watched places have to move with their coordinates.
        if (moved) engine.refresh()
        return allRefreshed
    }
}
