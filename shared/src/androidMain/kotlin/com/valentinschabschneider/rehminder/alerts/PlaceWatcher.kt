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
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import kotlinx.coroutines.tasks.await

/** Android allows this many watched places per app. */
private const val MAX_WATCHED = 100

/**
 * Lets Android watch the places and wake the app when one is reached, so the app never tracks the location itself.
 *
 * Android can't list what it watches, so the watched places are remembered here. Registering a place again
 * while the user is leaving it could swallow the event, so only changes are passed on.
 */
internal class PlaceWatcher(private val context: Context) {
    private val client = LocationServices.getGeofencingClient(context)
    private val watched = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    suspend fun watch(reminders: List<Reminder>) {
        if (!isAllowed()) return forget(context)
        val wanted = reminders.take(MAX_WATCHED).associateBy { it.id }
        val before = watched.all

        val removed = before.keys - wanted.keys
        if (removed.isNotEmpty()) attempt {
            client.removeGeofences(removed.toList()).await()
            watched.edit { removed.forEach(::remove) }
        }

        val changed = wanted.values.filter { before[it.id] != it.fingerprint() }
        for ((trigger, group) in changed.groupBy { it.placeTrigger }) attempt {
            add(trigger, group)
            watched.edit { group.forEach { putString(it.id, it.fingerprint()) } }
        }
    }

    @SuppressLint("MissingPermission") // Checked in watch().
    private suspend fun add(trigger: PlaceTrigger, reminders: List<Reminder>) {
        val request = GeofencingRequest.Builder()
            // Someone who is already at the place is reminded right away.
            .setInitialTrigger(if (trigger == PlaceTrigger.Arrive) GeofencingRequest.INITIAL_TRIGGER_ENTER else 0)
            .addGeofences(reminders.map { it.toGeofence() })
            .build()
        client.addGeofences(request, AlertReceiver.placeReached(context)).await()
    }

    private fun Reminder.toGeofence(): Geofence {
        val place = place!!
        val transition = when (placeTrigger) {
            PlaceTrigger.Arrive -> Geofence.GEOFENCE_TRANSITION_ENTER
            PlaceTrigger.Leave -> Geofence.GEOFENCE_TRANSITION_EXIT
        }
        return Geofence.Builder()
            .setRequestId(id)
            .setCircularRegion(place.location.latitude, place.location.longitude, place.radiusM.toFloat())
            .setTransitionTypes(transition)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .build()
    }

    private fun Reminder.fingerprint() = "${place?.location} ${place?.radiusM} $placeTrigger $notBefore"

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

        /** Android drops all watched places on a restart and when location is turned off. */
        fun forget(context: Context) =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { clear() }
    }
}
