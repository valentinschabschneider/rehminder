package com.valentinschabschneider.rehminder.data

import com.valentinschabschneider.rehminder.FoundPlace
import com.valentinschabschneider.rehminder.calendar.EventLink
import com.valentinschabschneider.rehminder.calendar.LinkedEvent
import com.valentinschabschneider.rehminder.domain.AlertState
import com.valentinschabschneider.rehminder.domain.AnyStore
import com.valentinschabschneider.rehminder.domain.StoreKind
import com.valentinschabschneider.rehminder.domain.DeadlineAction
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.Nag
import com.valentinschabschneider.rehminder.domain.Occasion
import com.valentinschabschneider.rehminder.domain.Place
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.Repeat
import com.valentinschabschneider.rehminder.domain.TravelMode
import com.valentinschabschneider.rehminder.domain.Trip
import com.valentinschabschneider.rehminder.domain.repeatAnchor
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The phone's database is the source of truth. Sync is a separate, optional step on top. */
class ReminderRepository(
    private val dao: ReminderDao,
    private val clock: Clock = Clock.System,
) {
    private val allPlaces: Flow<List<Place>> = dao.observePlaces().map { rows -> rows.map { it.toDomain() } }

    /** The places the user saved for next time. */
    val places: Flow<List<Place>> = allPlaces.map { all -> all.filter { it.isSaved } }

    val reminders: Flow<List<Reminder>> = combine(dao.observeReminders(), allPlaces) { rows, places ->
        val byId = places.associateBy { it.id }
        rows.map { it.toDomain(byId[it.placeId]) }
    }

    suspend fun open(): List<Reminder> = reminders.first().filter { !it.isDone }

    suspend fun find(id: String): Reminder? = reminders.first().find { it.id == id }

    /** How the user travelled on their last trip, the default for the next one. */
    suspend fun usualTravelMode(): TravelMode =
        dao.lastTravelMode()?.let { stored -> TravelMode.entries.find { it.storedName == stored } } ?: TravelMode.Transit

    /** Also stores a one-time place, which only exists once its reminder is saved. */
    suspend fun save(reminder: Reminder) {
        val place = reminder.place
        if (place != null && dao.countPlaces(place.id) == 0) dao.insertPlace(place.toEntity(now()))
        val created = dao.createdAt(reminder.id)
        dao.save(reminder.toEntity(createdAt = created ?: now(), updatedAt = now()))
        dao.deleteUnusedOneTimePlaces(now())
    }

    /**
     * Stores times that this phone worked out on its own, such as the next time of a missed repeat. Not a change by
     * the user, so it isn't synced: every phone works it out itself, and it must not win over a real edit.
     */
    suspend fun moveOn(reminder: Reminder) = dao.change(reminder.id) { it.withTimesOf(reminder) }

    suspend fun setDone(id: String, done: Boolean) {
        val now = now()
        dao.setCompleted(id, completedAt = if (done) now else null, now = now)
    }

    suspend fun delete(id: String) {
        dao.delete(id, now())
        dao.deleteUnusedOneTimePlaces(now())
    }

    suspend fun setAlerts(id: String, alerts: AlertState) = dao.setAlerts(
        id,
        startedAt = alerts.startedAt,
        deadlineAlertedAt = alerts.deadlineAlertedAt,
        snoozedUntil = alerts.snoozedUntil,
        leaveAt = alerts.leaveAt,
        tripCheckedAt = alerts.tripCheckedAt,
        shownAt = alerts.shownAt,
        warnedAt = alerts.warnedAt,
    )

    suspend fun addPlace(place: Place) = dao.insertPlace(place.toEntity(now()))

    suspend fun deletePlace(id: String) = dao.deletePlace(id, now())

    /** Only places that can still matter, because every refresh costs money. */
    suspend fun placesToRefresh(now: Instant): List<Place> {
        val used = open().mapNotNull { it.place?.id }.toSet()
        return allPlaces.first().filter { (it.isSaved || it.id in used) && it.needsRefresh(now) }
    }

    suspend fun setLocation(id: String, found: FoundPlace, fetchedAt: Instant) = dao.setLocation(
        id,
        latitude = found.location.latitude,
        longitude = found.location.longitude,
        address = found.address,
        fetchedAt = fetchedAt,
    )

    private fun now() = clock.now()
}

internal fun PlaceEntity.toDomain() = Place(
    id = id,
    name = name,
    location = GeoPoint(latitude, longitude),
    radiusM = radiusM,
    googlePlaceId = googlePlaceId,
    address = address,
    isSaved = isSaved,
    locationFetchedAt = locationFetchedAt,
)

internal fun Place.toEntity(now: Instant) = PlaceEntity(
    id = id,
    name = name,
    latitude = location.latitude,
    longitude = location.longitude,
    radiusM = radiusM,
    createdAt = now,
    updatedAt = now,
    googlePlaceId = googlePlaceId,
    address = address,
    isSaved = isSaved,
    locationFetchedAt = locationFetchedAt,
)

internal fun ReminderEntity.toDomain(place: Place?) = Reminder(
    id = id,
    title = title,
    notes = notes,
    notBefore = notBefore,
    place = place,
    placeTrigger = if (placeTrigger == "leave") PlaceTrigger.Leave else PlaceTrigger.Arrive,
    deadline = deadline,
    deadlineAction = if (deadlineAction == "notify") DeadlineAction.Notify else DeadlineAction.Ring,
    completedAt = completedAt,
    alerts = AlertState(
        startedAt = startedAt,
        deadlineAlertedAt = deadlineAlertedAt,
        snoozedUntil = snoozedUntil,
        leaveAt = leaveAt,
        tripCheckedAt = tripCheckedAt,
        shownAt = shownAt,
        warnedAt = warnedAt,
    ),
    trip = trip(),
    anyStore = anyStore(),
    linkedEvent = linkedEvent(),
    nag = Nag.entries.find { it.storedName == nag } ?: Nag.Gently,
    repeat = Repeat.parse(repeats),
    occasion = occasion(),
    timeZone = timeZone,
)

/** The same row, with the times that a repeating reminder has moved on to and what was alerted for them. */
internal fun ReminderEntity.withTimesOf(moved: Reminder) = copy(
    notBefore = moved.notBefore,
    deadline = moved.deadline,
    arriveBy = moved.trip?.arriveBy ?: arriveBy,
    repeats = moved.repeat?.storedName ?: repeats,
    occasionDate = moved.occasion?.date ?: occasionDate,
    timeZone = moved.timeZone,
    startedAt = moved.alerts.startedAt,
    deadlineAlertedAt = moved.alerts.deadlineAlertedAt,
    snoozedUntil = moved.alerts.snoozedUntil,
    leaveAt = moved.alerts.leaveAt,
    tripCheckedAt = moved.alerts.tripCheckedAt,
    shownAt = moved.alerts.shownAt,
    warnedAt = moved.alerts.warnedAt,
)

private fun ReminderEntity.occasion(): Occasion? =
    Occasion(occasionName ?: return null, occasionDate ?: return null)

private fun ReminderEntity.anyStore(): AnyStore? {
    val query = storeQuery ?: return null
    val kind = StoreKind.entries.find { it.storedName == storeKind } ?: return null
    return AnyStore(kind, query)
}

/** As in the Supabase check constraint. */
internal val StoreKind.storedName get() = name.lowercase()

private fun ReminderEntity.linkedEvent(): LinkedEvent? {
    val link = EventLink(calendarEventId ?: return null, calendarOriginalBegin ?: return null)
    return LinkedEvent(link, calendarSeenBegin ?: return null)
}

/** As in the Supabase check constraint. */
internal val Nag.storedName get() = name.lowercase()

private fun ReminderEntity.trip(): Trip? {
    val arriveBy = arriveBy ?: return null
    val mode = TravelMode.entries.find { it.storedName == travelMode } ?: return null
    return Trip(arriveBy, mode, (travelBufferMin ?: 0).minutes)
}

/** As in the Supabase check constraint. */
internal val TravelMode.storedName get() = name.lowercase()

internal fun Reminder.toEntity(createdAt: Instant, updatedAt: Instant) = ReminderEntity(
    id = id,
    title = title,
    notes = notes,
    // A trip has its own times, and the server refuses a trip with others.
    notBefore = notBefore.takeIf { trip == null },
    placeId = place?.id,
    placeTrigger = when {
        !hasPlace -> null
        anyStore != null -> "arrive"
        placeTrigger == PlaceTrigger.Leave -> "leave"
        else -> "arrive"
    },
    deadline = deadline.takeIf { trip == null },
    deadlineAction = when (deadlineAction) {
        DeadlineAction.Ring -> "ring"
        DeadlineAction.Notify -> "notify"
    },
    completedAt = completedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    startedAt = alerts.startedAt,
    deadlineAlertedAt = alerts.deadlineAlertedAt,
    snoozedUntil = alerts.snoozedUntil,
    arriveBy = trip?.arriveBy,
    travelMode = trip?.mode?.storedName,
    travelBufferMin = trip?.buffer?.inWholeMinutes?.toInt(),
    leaveAt = alerts.leaveAt,
    tripCheckedAt = alerts.tripCheckedAt,
    storeKind = anyStore?.kind?.storedName,
    storeQuery = anyStore?.query,
    calendarEventId = linkedEvent?.link?.eventId,
    calendarOriginalBegin = linkedEvent?.link?.originalBegin,
    calendarSeenBegin = linkedEvent?.seenBegin,
    nag = nag.storedName,
    // Without any time there is nothing to count the next times from.
    repeats = repeat?.storedName.takeIf { repeatAnchor != null },
    occasionName = occasion?.name,
    occasionDate = occasion?.date,
    shownAt = alerts.shownAt,
    warnedAt = alerts.warnedAt,
    timeZone = timeZone.takeIf { repeat != null && repeatAnchor != null },
)
