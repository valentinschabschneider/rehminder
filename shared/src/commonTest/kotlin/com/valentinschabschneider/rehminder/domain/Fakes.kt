package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.PlaceEntity
import com.valentinschabschneider.rehminder.data.ReminderDao
import com.valentinschabschneider.rehminder.data.ReminderEntity
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class FakeClock(var time: Instant) : Clock {
    override fun now() = time
}

internal class FakePhone : AlertPlatform {
    val shown = mutableListOf<Alert>()
    var wakeUp: Instant? = null
    var wakeUpRings = false
    var watched = emptyList<String>()

    override suspend fun show(reminder: Reminder, alert: Alert) {
        shown += alert
    }

    override fun hide(reminderId: String) = Unit

    override fun wakeUpAt(time: Instant?, rings: Boolean) {
        wakeUp = time
        wakeUpRings = rings
    }

    override suspend fun watchPlaces(reminders: List<Reminder>) {
        watched = reminders.map { it.id }
    }
}

internal class FakeDao : ReminderDao {
    private val reminders = MutableStateFlow(emptyList<ReminderEntity>())
    private val places = MutableStateFlow(emptyList<PlaceEntity>())

    override fun observeReminders() = reminders
    override fun observePlaces() = places
    override suspend fun countPlaces(id: String) = places.value.count { it.id == id }
    override suspend fun lastTravelMode() = reminders.value
        .filter { it.travelMode != null && it.deletedAt == null }.maxByOrNull { it.updatedAt }?.travelMode

    override suspend fun createdAt(id: String) = reminders.value.find { it.id == id }?.createdAt
    override suspend fun find(id: String) = reminders.value.find { it.id == id }
    override suspend fun save(reminder: ReminderEntity) =
        reminders.update { all -> all.filter { it.id != reminder.id } + reminder }

    override suspend fun setCompleted(id: String, completedAt: Instant?, now: Instant) =
        edit(id) { it.copy(completedAt = completedAt) }

    override suspend fun markDeleted(id: String, now: Instant) = reminders.update { all -> all.filter { it.id != id } }
    override suspend fun hasAccount() = true
    override suspend fun removeDeletedReminders() = Unit
    override suspend fun removeDeletedPlaces() = Unit

    override suspend fun setAlerts(
        id: String,
        startedAt: Instant?,
        deadlineAlertedAt: Instant?,
        snoozedUntil: Instant?,
        leaveAt: Instant?,
        tripCheckedAt: Instant?,
        shownAt: Instant?,
        warnedAt: Instant?,
    ) = edit(id) {
        it.copy(
            startedAt = startedAt,
            deadlineAlertedAt = deadlineAlertedAt,
            snoozedUntil = snoozedUntil,
            leaveAt = leaveAt,
            tripCheckedAt = tripCheckedAt,
            shownAt = shownAt,
            warnedAt = warnedAt,
        )
    }

    override suspend fun insertPlace(place: PlaceEntity) = places.update { it + place }
    override suspend fun markPlaceDeleted(id: String, now: Instant) = places.update { all -> all.filter { it.id != id } }

    override suspend fun markUnusedOneTimePlacesDeleted(now: Instant) {
        val used = reminders.value.mapNotNull { it.placeId }.toSet()
        places.update { all -> all.filter { it.isSaved || it.id in used } }
    }

    override suspend fun setLocation(id: String, latitude: Double, longitude: Double, address: String?, fetchedAt: Instant) =
        places.update { all ->
            all.map {
                if (it.id != id) return@map it
                it.copy(latitude = latitude, longitude = longitude, address = address, locationFetchedAt = fetchedAt)
            }
        }

    private fun edit(id: String, transform: (ReminderEntity) -> ReminderEntity) =
        reminders.update { all -> all.map { if (it.id == id) transform(it) else it } }
}

/** Answers with [leaveAt] and counts the lookups. */
internal class FakeTravelTimes(var leaveAt: Instant?) : TravelTimes {
    var lookups = 0

    override suspend fun leaveAt(from: GeoPoint, to: GeoPoint, trip: Trip, now: Instant, previous: Instant?): Instant? {
        lookups++
        return leaveAt
    }
}
