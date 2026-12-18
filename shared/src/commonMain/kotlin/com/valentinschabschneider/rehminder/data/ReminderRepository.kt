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
import kotlinx.datetime.LocalDate
import com.valentinschabschneider.rehminder.domain.Place
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.Repeat
import com.valentinschabschneider.rehminder.domain.TravelMode
import com.valentinschabschneider.rehminder.domain.Trip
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
        startedAt = alerts.startedAt?.toEpochMilliseconds(),
        deadlineAlertedAt = alerts.deadlineAlertedAt?.toEpochMilliseconds(),
        snoozedUntil = alerts.snoozedUntil?.toEpochMilliseconds(),
        leaveAt = alerts.leaveAt?.toEpochMilliseconds(),
        tripCheckedAt = alerts.tripCheckedAt?.toEpochMilliseconds(),
        shownAt = alerts.shownAt?.toEpochMilliseconds(),
        warnedAt = alerts.warnedAt?.toEpochMilliseconds(),
    )

    suspend fun addPlace(place: Place) = dao.insertPlace(place.toEntity(now()))

    suspend fun deletePlace(id: String) = dao.deletePlace(id, now())

    suspend fun placesToRefresh(now: Instant): List<Place> = allPlaces.first().filter { it.needsRefresh(now) }

    suspend fun setLocation(id: String, found: FoundPlace, fetchedAt: Instant) = dao.setLocation(
        id,
        latitude = found.location.latitude,
        longitude = found.location.longitude,
        address = found.address,
        fetchedAt = fetchedAt.toEpochMilliseconds(),
    )

    private fun now() = clock.now().toEpochMilliseconds()
}

internal fun PlaceEntity.toDomain() = Place(
    id = id,
    name = name,
    location = GeoPoint(latitude, longitude),
    radiusM = radiusM,
    googlePlaceId = googlePlaceId,
    address = address,
    isSaved = isSaved,
    locationFetchedAt = locationFetchedAt?.let(Instant::fromEpochMilliseconds),
)

internal fun Place.toEntity(now: Long) = PlaceEntity(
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
    locationFetchedAt = locationFetchedAt?.toEpochMilliseconds(),
)

internal fun ReminderEntity.toDomain(place: Place?) = Reminder(
    id = id,
    title = title,
    notes = notes,
    notBefore = notBefore?.let(Instant::fromEpochMilliseconds),
    place = place,
    placeTrigger = if (placeTrigger == "leave") PlaceTrigger.Leave else PlaceTrigger.Arrive,
    deadline = deadline?.let(Instant::fromEpochMilliseconds),
    deadlineAction = if (deadlineAction == "notify") DeadlineAction.Notify else DeadlineAction.Ring,
    completedAt = completedAt?.let(Instant::fromEpochMilliseconds),
    alerts = AlertState(
        startedAt = startedAt?.let(Instant::fromEpochMilliseconds),
        deadlineAlertedAt = deadlineAlertedAt?.let(Instant::fromEpochMilliseconds),
        snoozedUntil = snoozedUntil?.let(Instant::fromEpochMilliseconds),
        leaveAt = leaveAt?.let(Instant::fromEpochMilliseconds),
        tripCheckedAt = tripCheckedAt?.let(Instant::fromEpochMilliseconds),
        shownAt = shownAt?.let(Instant::fromEpochMilliseconds),
        warnedAt = warnedAt?.let(Instant::fromEpochMilliseconds),
    ),
    trip = trip(),
    anyStore = anyStore(),
    linkedEvent = linkedEvent(),
    nag = Nag.entries.find { it.storedName == nag } ?: Nag.Gently,
    repeat = Repeat.parse(repeats),
    occasion = occasion(),
)

private fun ReminderEntity.occasion(): Occasion? {
    val date = occasionDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    return Occasion(occasionName ?: return null, date)
}

private fun ReminderEntity.anyStore(): AnyStore? {
    val query = storeQuery ?: return null
    val kind = StoreKind.entries.find { it.storedName == storeKind } ?: return null
    return AnyStore(kind, query)
}

/** As in the Supabase check constraint. */
internal val StoreKind.storedName get() = name.lowercase()

private fun ReminderEntity.linkedEvent(): LinkedEvent? {
    val link = EventLink(calendarEventId ?: return null, Instant.fromEpochMilliseconds(calendarOriginalBegin ?: return null))
    return LinkedEvent(link, Instant.fromEpochMilliseconds(calendarSeenBegin ?: return null))
}

/** As in the Supabase check constraint. */
internal val Nag.storedName get() = name.lowercase()

private fun ReminderEntity.trip(): Trip? {
    val arriveBy = arriveBy ?: return null
    val mode = TravelMode.entries.find { it.storedName == travelMode } ?: return null
    return Trip(Instant.fromEpochMilliseconds(arriveBy), mode, (travelBufferMin ?: 0).minutes)
}

/** As in the Supabase check constraint. */
internal val TravelMode.storedName get() = name.lowercase()

internal fun Reminder.toEntity(createdAt: Long, updatedAt: Long) = ReminderEntity(
    id = id,
    title = title,
    notes = notes,
    notBefore = notBefore?.toEpochMilliseconds(),
    placeId = place?.id,
    placeTrigger = when {
        !hasPlace -> null
        anyStore != null -> "arrive"
        placeTrigger == PlaceTrigger.Leave -> "leave"
        else -> "arrive"
    },
    deadline = deadline?.toEpochMilliseconds(),
    deadlineAction = when (deadlineAction) {
        DeadlineAction.Ring -> "ring"
        DeadlineAction.Notify -> "notify"
    },
    completedAt = completedAt?.toEpochMilliseconds(),
    createdAt = createdAt,
    updatedAt = updatedAt,
    startedAt = alerts.startedAt?.toEpochMilliseconds(),
    deadlineAlertedAt = alerts.deadlineAlertedAt?.toEpochMilliseconds(),
    snoozedUntil = alerts.snoozedUntil?.toEpochMilliseconds(),
    arriveBy = trip?.arriveBy?.toEpochMilliseconds(),
    travelMode = trip?.mode?.storedName,
    travelBufferMin = trip?.buffer?.inWholeMinutes?.toInt(),
    leaveAt = alerts.leaveAt?.toEpochMilliseconds(),
    tripCheckedAt = alerts.tripCheckedAt?.toEpochMilliseconds(),
    storeKind = anyStore?.kind?.storedName,
    storeQuery = anyStore?.query,
    calendarEventId = linkedEvent?.link?.eventId,
    calendarOriginalBegin = linkedEvent?.link?.originalBegin?.toEpochMilliseconds(),
    calendarSeenBegin = linkedEvent?.seenBegin?.toEpochMilliseconds(),
    nag = nag.storedName,
    repeats = repeat?.storedName,
    occasionName = occasion?.name,
    occasionDate = occasion?.date?.toString(),
    shownAt = alerts.shownAt?.toEpochMilliseconds(),
    warnedAt = alerts.warnedAt?.toEpochMilliseconds(),
)
