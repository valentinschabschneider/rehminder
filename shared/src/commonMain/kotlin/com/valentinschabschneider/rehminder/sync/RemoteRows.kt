package com.valentinschabschneider.rehminder.sync

import com.valentinschabschneider.rehminder.data.PlaceEntity
import com.valentinschabschneider.rehminder.data.ReminderEntity
import com.valentinschabschneider.rehminder.data.toDomain
import com.valentinschabschneider.rehminder.data.withTimesOf
import com.valentinschabschneider.rehminder.domain.Repeat
import com.valentinschabschneider.rehminder.domain.catchUp
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The rows of the Supabase tables in supabase/migrations. Times are sent as ISO 8601 text.
// user_id is left out: the server fills it in from the sign-in and only ever returns the user's own rows.

@Serializable
data class RemotePlace(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    @SerialName("radius_m") val radiusM: Int,
    @SerialName("google_place_id") val googlePlaceId: String?,
    val address: String?,
    @SerialName("is_saved") val isSaved: Boolean,
    @SerialName("location_fetched_at") val locationFetchedAt: Instant?,
    @SerialName("created_at") val createdAt: Instant,
    @SerialName("updated_at") val updatedAt: Instant,
    @SerialName("deleted_at") val deletedAt: Instant?,
    /** Set by the server. Not sent with uploads. */
    @SerialName("synced_at") val syncedAt: Instant? = null,
)

@Serializable
data class RemoteReminder(
    val id: String,
    val title: String,
    val notes: String,
    @SerialName("not_before") val notBefore: Instant?,
    @SerialName("place_id") val placeId: String?,
    @SerialName("place_trigger") val placeTrigger: String?,
    val deadline: Instant?,
    @SerialName("deadline_action") val deadlineAction: String,
    @SerialName("completed_at") val completedAt: Instant?,
    @SerialName("created_at") val createdAt: Instant,
    @SerialName("updated_at") val updatedAt: Instant,
    @SerialName("deleted_at") val deletedAt: Instant?,
    @SerialName("synced_at") val syncedAt: Instant? = null,
    @SerialName("arrive_by") val arriveBy: Instant? = null,
    @SerialName("travel_mode") val travelMode: String? = null,
    @SerialName("travel_buffer_min") val travelBufferMin: Int? = null,
    @SerialName("store_kind") val storeKind: String? = null,
    @SerialName("store_query") val storeQuery: String? = null,
    val nag: String = "gently",
    val repeats: String? = null,
    @SerialName("occasion_name") val occasionName: String? = null,
    @SerialName("occasion_date") val occasionDate: LocalDate? = null,
    @SerialName("time_zone") val timeZone: String? = null,
)

internal fun PlaceEntity.toRemote() = RemotePlace(
    id = id,
    name = name,
    latitude = latitude,
    longitude = longitude,
    radiusM = radiusM,
    googlePlaceId = googlePlaceId,
    address = address,
    isSaved = isSaved,
    locationFetchedAt = locationFetchedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

internal fun RemotePlace.toEntity() = PlaceEntity(
    id = id,
    name = name,
    latitude = latitude,
    longitude = longitude,
    radiusM = radiusM,
    createdAt = createdAt,
    updatedAt = updatedAt.inMillis(),
    deletedAt = deletedAt,
    needsSync = false,
    googlePlaceId = googlePlaceId,
    address = address,
    isSaved = isSaved,
    locationFetchedAt = locationFetchedAt?.inMillis(),
)

internal fun ReminderEntity.toRemote() = RemoteReminder(
    id = id,
    title = title,
    notes = notes,
    notBefore = notBefore,
    placeId = placeId,
    placeTrigger = placeTrigger,
    deadline = deadline,
    deadlineAction = deadlineAction,
    completedAt = completedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
    arriveBy = arriveBy,
    travelMode = travelMode,
    travelBufferMin = travelBufferMin,
    storeKind = storeKind,
    storeQuery = storeQuery,
    nag = nag,
    repeats = repeats,
    occasionName = occasionName,
    occasionDate = occasionDate,
    timeZone = timeZone,
)

/**
 * The row as this phone stores it. What this phone has already alerted about only stays while the schedule does:
 * other phones don't share it, and a new time has to alert again.
 */
internal fun RemoteReminder.toEntity(local: ReminderEntity?, now: Instant, zone: TimeZone): ReminderEntity {
    // Phones move a missed repeat on without syncing that, so the server can still have an older time than this phone.
    val incoming = toNewEntity().caughtUp(now, zone)
    val current = local?.caughtUp(now, zone) ?: return incoming
    val linked = incoming.copy(
        calendarEventId = current.calendarEventId,
        calendarOriginalBegin = current.calendarOriginalBegin,
        calendarSeenBegin = current.calendarSeenBegin,
    )
    if (!linked.hasScheduleOf(current)) {
        // As when "done" is taken back on this phone: a deadline that has already passed doesn't ring on the spot.
        val reopened = current.completedAt != null && linked.completedAt == null
        return if (reopened && linked.deadline != null && linked.deadline <= now) linked.copy(deadlineAlertedAt = now) else linked
    }
    return linked.copy(
        startedAt = current.startedAt,
        deadlineAlertedAt = current.deadlineAlertedAt,
        snoozedUntil = current.snoozedUntil,
        leaveAt = current.leaveAt,
        tripCheckedAt = current.tripCheckedAt,
        shownAt = current.shownAt,
        warnedAt = current.warnedAt,
    )
}

private fun RemoteReminder.toNewEntity() = ReminderEntity(
    id = id,
    title = title,
    notes = notes,
    notBefore = notBefore,
    placeId = placeId,
    placeTrigger = placeTrigger,
    deadline = deadline,
    deadlineAction = deadlineAction,
    completedAt = completedAt,
    createdAt = createdAt,
    updatedAt = updatedAt.inMillis(),
    deletedAt = deletedAt,
    needsSync = false,
    arriveBy = arriveBy,
    travelMode = travelMode,
    travelBufferMin = travelBufferMin,
    storeKind = storeKind,
    storeQuery = storeQuery,
    nag = nag,
    repeats = repeats,
    occasionName = occasionName,
    occasionDate = occasionDate,
    timeZone = timeZone,
)

private fun ReminderEntity.caughtUp(now: Instant, zone: TimeZone): ReminderEntity =
    if (deletedAt != null) this else toDomain(place = null).catchUp(now, zone)?.let(::withTimesOf) ?: this

/** False when this has to alert again even if [before] already did. */
private fun ReminderEntity.hasScheduleOf(before: ReminderEntity) =
    notBefore == before.notBefore && deadline == before.deadline &&
        placeId == before.placeId && placeTrigger == before.placeTrigger &&
        arriveBy == before.arriveBy && travelMode == before.travelMode && travelBufferMin == before.travelBufferMin &&
        storeKind == before.storeKind && storeQuery == before.storeQuery &&
        // The remembered day of the month is filled in later and changes no time.
        Repeat.parse(repeats)?.copy(dayOfMonth = null) == Repeat.parse(before.repeats)?.copy(dayOfMonth = null) &&
        (completedAt != null || before.completedAt == null)

/** True when a notification for [before] no longer fits. Whatever was shown has left one of these marks. */
internal fun ReminderEntity.outdatesAlertsOf(before: ReminderEntity) =
    startedAt != before.startedAt || deadlineAlertedAt != before.deadlineAlertedAt ||
        shownAt != before.shownAt || warnedAt != before.warnedAt

/** As exact as the phone's database. The server is more exact when it corrects a phone's wrong clock. */
internal fun Instant.inMillis() = Instant.fromEpochMilliseconds(toEpochMilliseconds())
