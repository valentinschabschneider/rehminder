package com.valentinschabschneider.rehminder.alerts

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.valentinschabschneider.rehminder.AppContainer
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.SNOOZE_LATER
import com.valentinschabschneider.rehminder.domain.SNOOZE_RING
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Implemented by the application, so that the app also works when only an alarm has started it. */
interface ContainerOwner {
    val container: AppContainer
    val alerts: AndroidAlerts
}

internal val Context.owner get() = applicationContext as ContainerOwner

/** Receives alarms, reached places, notification buttons, restarts of the phone and changes of its clock or time zone. */
class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                handle(context, intent)
            } finally {
                result.finish()
            }
        }
    }

    private suspend fun handle(context: Context, intent: Intent) {
        val engine = context.owner.container.engine
        val id = intent.data?.schemeSpecificPart.orEmpty()
        when (intent.action) {
            DONE -> engine.setDone(id, true)
            LATER -> engine.snooze(id, SNOOZE_LATER)
            RING_AGAIN -> engine.snooze(id, SNOOZE_RING)
            SILENCE -> context.owner.container.repository.find(id)?.let { context.owner.alerts.silence(it) }
            PLACE_REACHED -> onPlaceReached(context, intent)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                PlaceWatcher.forget(context)
                engine.refresh()
            }
            // Also when the clock or the time zone changed, which moves repeating reminders and the next alarm.
            else -> engine.refresh()
        }
    }

    private suspend fun onPlaceReached(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        val engine = context.owner.container.engine
        if (event.hasError()) {
            PlaceWatcher.forget(context)
            return engine.refresh()
        }
        val trigger = when (event.geofenceTransition) {
            // Staying a while at a store counts as arriving there.
            Geofence.GEOFENCE_TRANSITION_ENTER, Geofence.GEOFENCE_TRANSITION_DWELL -> PlaceTrigger.Arrive
            Geofence.GEOFENCE_TRANSITION_EXIT -> PlaceTrigger.Leave
            else -> return
        }
        val fenceIds = event.triggeringGeofences.orEmpty().map { it.requestId }
        if (PlaceWatcher.AREA in fenceIds) context.owner.alerts.movedAway()
        val open = context.owner.container.repository.open()
        // Also when nothing starts: the refresh afterwards watches the stores around the new position.
        engine.onPlaceReached(PlaceWatcher.reminderIds(fenceIds, open), trigger)
    }

    companion object {
        internal const val DONE = "rehminder.DONE"
        internal const val LATER = "rehminder.LATER"
        internal const val RING_AGAIN = "rehminder.RING_AGAIN"
        private const val SILENCE = "rehminder.SILENCE"
        private const val WAKE_UP = "rehminder.WAKE_UP"
        private const val PLACE_REACHED = "rehminder.PLACE_REACHED"

        internal fun wakeUp(context: Context) = pending(context, WAKE_UP)

        internal fun silence(context: Context, reminderId: String) = pending(context, SILENCE, reminderId)

        internal fun action(context: Context, action: String, reminderId: String) =
            pending(context, action, reminderId)

        /** Mutable, because Play services adds the reached places. */
        internal fun placeReached(context: Context) =
            pending(context, PLACE_REACHED, mutability = PendingIntent.FLAG_MUTABLE)

        private fun pending(
            context: Context,
            action: String,
            reminderId: String? = null,
            mutability: Int = PendingIntent.FLAG_IMMUTABLE,
        ): PendingIntent {
            // The id is part of the address, because Android otherwise treats the intents as the same.
            val intent = Intent(action, reminderId?.let { "reminder:$it".toUri() }, context, AlertReceiver::class.java)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutability)
        }
    }
}
