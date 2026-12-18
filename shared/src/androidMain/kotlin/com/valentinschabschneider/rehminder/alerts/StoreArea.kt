package com.valentinschabschneider.rehminder.alerts

import android.content.Context
import androidx.core.content.edit
import com.valentinschabschneider.rehminder.PlaceSearch
import com.valentinschabschneider.rehminder.domain.AnyStore
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.STORE_SEARCH_RADIUS_M
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Google allows keeping coordinates for 30 days. Stores also open and close, so they are looked up well before. */
private val SEARCH_AGAIN_AFTER = 7.days

/** Without internet, the search is tried again after this long, not on every wake-up. */
private val RETRY_AFTER = 15.minutes

/** The matching stores around where the phone was, for each "any Billa" or "any supermarket" rule. */
@Serializable
internal data class Area(
    val latitude: Double,
    val longitude: Double,
    /** By [AnyStore.key], closest first. */
    val stores: Map<String, List<Store>>,
    val searchedAt: Long,
    val failedAt: Long? = null,
) {
    val center get() = GeoPoint(latitude, longitude)
}

@Serializable
internal data class Store(val id: String, val latitude: Double, val longitude: Double) {
    val location get() = GeoPoint(latitude, longitude)
}

/**
 * Looks up the stores near the phone and keeps them, only on this phone, until the phone has moved away.
 * Only the rule is synced: other phones look up their own stores.
 */
internal class StoreArea(private val context: Context) {
    private val file = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Null when the phone's position isn't known and nothing was looked up before. */
    suspend fun around(
        rules: List<AnyStore>,
        search: PlaceSearch,
        now: Instant,
        locate: suspend () -> GeoPoint?,
    ): Area? {
        val saved = load()
        val nowMs = now.toEpochMilliseconds()
        val current = saved?.takeIf { nowMs - it.searchedAt < SEARCH_AGAIN_AFTER.inWholeMilliseconds }
        val missing = rules.filter { current == null || it.key !in current.stores }
        if (missing.isEmpty()) return current
        if (saved?.failedAt != null && nowMs - saved.failedAt < RETRY_AFTER.inWholeMilliseconds) return saved

        // New rules are looked up around the same center, so that they leave the area together.
        val center = current?.center ?: locate() ?: return saved
        val found = missing.associate { it.key to search.nearby(it, center, STORE_SEARCH_RADIUS_M) }
        val stores = current?.stores.orEmpty() + found.mapNotNull { (key, places) ->
            places?.let { key to it.map { place -> Store(place.placeId, place.location.latitude, place.location.longitude) } }
        }
        val area = Area(
            center.latitude,
            center.longitude,
            stores.filterKeys { key -> rules.any { it.key == key } },
            searchedAt = current?.searchedAt ?: nowMs,
            failedAt = nowMs.takeIf { found.values.any { it == null } },
        )
        file.edit { putString(AREA, Json.encodeToString(area)) }
        return area
    }

    /** The phone left the area, so the stores are looked up again around where it is now. Until then, the old ones stay. */
    fun moved() {
        val area = load() ?: return
        file.edit { putString(AREA, Json.encodeToString(area.copy(searchedAt = 0, failedAt = null))) }
    }

    private fun load(): Area? = file.getString(AREA, null)?.let {
        runCatching { Json.decodeFromString<Area>(it) }.getOrNull()
    }

    private companion object {
        const val FILE = "store_area"
        const val AREA = "area"
    }
}
