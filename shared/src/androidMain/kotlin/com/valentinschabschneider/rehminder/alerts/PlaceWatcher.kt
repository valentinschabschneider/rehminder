package com.valentinschabschneider.rehminder.alerts

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.util.Log
import androidx.core.content.edit
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.valentinschabschneider.rehminder.domain.DEFAULT_RADIUS_M
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.STORES_PER_RULE
import com.valentinschabschneider.rehminder.domain.STORE_AREA_RADIUS_M
import com.valentinschabschneider.rehminder.domain.STORE_STAY_MS
import kotlin.time.Clock
import kotlinx.coroutines.tasks.await

/** Android allows this many watched places per app. */
private const val MAX_WATCHED = 100

/** A circle for Android to watch. */
private data class Fence(
    val center: GeoPoint,
    val radiusM: Int,
    val transition: Int,
    /** What to report when the phone is already inside: the same as [transition], or nothing. */
    val initialTrigger: Int,
    /** Changes whenever the fence must be registered again, also when the circle stays the same. */
    val fingerprint: String,
)

/**
 * Lets Android watch the places and wake the app when one is reached, so the app never tracks the location itself.
 *
 * Android can't list what it watches, so the watched places are remembered here. Registering a place again
 * while the user is leaving it could swallow the event, so only changes are passed on.
 *
 * For "any Billa" or "any supermarket", the closest matching stores are watched, together with a large circle around
 * where they were looked up. Leaving that circle means looking them up again, see [StoreArea].
 */
internal class PlaceWatcher(private val context: Context) {
    private val client = LocationServices.getGeofencingClient(context)
    private val watched = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val stores = StoreArea(context)

    /** The phone left the circle around the watched stores. */
    fun moved() = stores.moved()

    suspend fun watch(reminders: List<Reminder>) {
        if (!isAllowed()) return forget(context)
        val wanted = fences(reminders)
        val before = watched.all

        val removed = before.keys - wanted.keys
        if (removed.isNotEmpty()) attempt {
            client.removeGeofences(removed.toList()).await()
            watched.edit { removed.forEach(::remove) }
        }

        val changed = wanted.filter { (id, fence) -> before[id] != fence.fingerprint }
        for ((initialTrigger, group) in changed.entries.groupBy { it.value.initialTrigger }) attempt {
            add(initialTrigger, group.associate { it.key to it.value })
            watched.edit { group.forEach { putString(it.key, it.value.fingerprint) } }
        }
    }

    private suspend fun fences(reminders: List<Reminder>): Map<String, Fence> {
        val fences = LinkedHashMap<String, Fence>()
        for (reminder in reminders.filter { it.place != null }.take(MAX_WATCHED)) {
            val place = reminder.place!!
            val arrive = reminder.placeTrigger == PlaceTrigger.Arrive
            val transition = if (arrive) Geofence.GEOFENCE_TRANSITION_ENTER else Geofence.GEOFENCE_TRANSITION_EXIT
            fences[reminder.id] = Fence(
                place.location,
                place.radiusM,
                transition,
                // Someone who is already at the place is reminded right away.
                initialTrigger = if (arrive) GeofencingRequest.INITIAL_TRIGGER_ENTER else 0,
                fingerprint = "${place.location} ${place.radiusM} ${reminder.placeTrigger} ${reminder.notBefore}",
            )
        }

        val byRule = reminders.filter { it.anyStore != null }.groupBy { it.anyStore!!.key }
        if (byRule.isEmpty() || fences.size >= MAX_WATCHED) return fences
        val rules = byRule.values.map { it.first().anyStore!! }
        val container = context.owner.container
        val area = stores.around(rules, container.placeSearch, Clock.System.now()) {
            container.device.currentLocation() ?: container.device.roughLocation()
        } ?: return fences

        fences[AREA] = Fence(
            area.center,
            STORE_AREA_RADIUS_M,
            Geofence.GEOFENCE_TRANSITION_EXIT,
            initialTrigger = 0,
            fingerprint = "${area.center}",
        )
        val perRule = minOf(STORES_PER_RULE, (MAX_WATCHED - fences.size) / byRule.size)
        for ((key, group) in byRule) {
            // A new reminder for the same stores registers them again, so that it starts if the user is already there.
            val ids = group.map { it.id }.sorted().joinToString(",")
            for (store in area.stores[key].orEmpty().take(perRule)) {
                fences["$STORE$key|${store.id}"] = Fence(
                    store.location,
                    DEFAULT_RADIUS_M,
                    Geofence.GEOFENCE_TRANSITION_DWELL,
                    GeofencingRequest.INITIAL_TRIGGER_DWELL,
                    fingerprint = "${store.location} $ids",
                )
            }
        }
        return fences
    }

    @SuppressLint("MissingPermission") // Checked in watch().
    private suspend fun add(initialTrigger: Int, fences: Map<String, Fence>) {
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(initialTrigger)
            .addGeofences(fences.map { (id, fence) -> fence.toGeofence(id) })
            .build()
        client.addGeofences(request, AlertReceiver.placeReached(context)).await()
    }

    private fun Fence.toGeofence(id: String) = Geofence.Builder()
        .setRequestId(id)
        .setCircularRegion(center.latitude, center.longitude, radiusM.toFloat())
        .setTransitionTypes(transition)
        .apply { if (transition == Geofence.GEOFENCE_TRANSITION_DWELL) setLoiteringDelay(STORE_STAY_MS) }
        .setExpirationDuration(Geofence.NEVER_EXPIRE)
        .build()

    private fun isAllowed() = listOf(ACCESS_FINE_LOCATION, ACCESS_BACKGROUND_LOCATION)
        .all { context.checkSelfPermission(it) == PERMISSION_GRANTED }

    /** A failure, such as location being turned off, is repaired by the next refresh. */
    private inline fun attempt(block: () -> Unit) = try {
        block()
    } catch (e: ApiException) {
        Log.w("Rehminder", "Places can't be watched right now: ${e.statusCode}")
        Unit
    }

    companion object {
        private const val FILE = "watched_places"

        /** The circle around where the stores were looked up. Reminder ids are UUIDs, so they never look like this. */
        const val AREA = "area"
        private const val STORE = "store|"

        /** Android drops all watched places on a restart and when location is turned off. */
        fun forget(context: Context) =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { clear() }

        /** The reminders that the reached places start: their own place, or one of their stores. */
        fun reminderIds(fenceIds: List<String>, reminders: List<Reminder>): List<String> {
            val ruleKeys = fenceIds.filter { it.startsWith(STORE) }
                .map { it.removePrefix(STORE).substringBeforeLast('|') }
                .toSet()
            return fenceIds.filter { it != AREA && !it.startsWith(STORE) } +
                reminders.filter { it.anyStore?.key in ruleKeys }.map { it.id }
        }
    }
}
