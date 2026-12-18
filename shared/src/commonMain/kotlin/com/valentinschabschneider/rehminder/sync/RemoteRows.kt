package com.valentinschabschneider.rehminder.sync

import com.valentinschabschneider.rehminder.data.PlaceEntity
import com.valentinschabschneider.rehminder.data.ReminderEntity
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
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
    updatedAt = updatedAt,
    deletedAt = deletedAt,
    needsSync = false,
    googlePlaceId = googlePlaceId,
    address = address,
    isSaved = isSaved,
    locationFetchedAt = locationFetchedAt,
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

/** What this phone has already alerted about stays as it is: other phones don't share it. */
internal fun RemoteReminder.toEntity(local: ReminderEntity?) = ReminderEntity(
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
    needsSync = false,
    startedAt = local?.startedAt,
    deadlineAlertedAt = local?.deadlineAlertedAt,
    snoozedUntil = local?.snoozedUntil,
    arriveBy = arriveBy,
    travelMode = travelMode,
    travelBufferMin = travelBufferMin,
    storeKind = storeKind,
    storeQuery = storeQuery,
    // A changed trip is planned again, from scratch.
    leaveAt = local?.leaveAt.takeIf { local?.arriveBy == arriveBy && local?.travelMode == travelMode },
    tripCheckedAt = local?.tripCheckedAt
        .takeIf { local?.arriveBy == arriveBy && local?.travelMode == travelMode },
    calendarEventId = local?.calendarEventId,
    calendarOriginalBegin = local?.calendarOriginalBegin,
    calendarSeenBegin = local?.calendarSeenBegin,
    nag = nag,
    repeats = repeats,
    occasionName = occasionName,
    occasionDate = occasionDate,
    timeZone = timeZone,
    shownAt = local?.shownAt,
    warnedAt = local?.warnedAt,
)
