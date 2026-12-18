package com.valentinschabschneider.rehminder.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

// These mirror the Supabase tables in supabase/migrations, except that the phone stores no user_id:
// the app works without an account. Times are stored as epoch milliseconds in UTC, see Converters.

@Entity(tableName = "places")
data class PlaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    @ColumnInfo(name = "radius_m") val radiusM: Int,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant? = null,
    /** True until this version has been uploaded. Stays true while there is no account. */
    @ColumnInfo(name = "needs_sync") val needsSync: Boolean = true,
    @ColumnInfo(name = "google_place_id") val googlePlaceId: String? = null,
    val address: String? = null,
    // Places from before one-time places existed were all saved.
    @ColumnInfo(name = "is_saved", defaultValue = "1") val isSaved: Boolean = true,
    @ColumnInfo(name = "location_fetched_at") val locationFetchedAt: Instant? = null,
)

@Entity(
    tableName = "reminders",
    foreignKeys = [
        ForeignKey(
            entity = PlaceEntity::class,
            parentColumns = ["id"],
            childColumns = ["place_id"],
        ),
    ],
    indices = [Index("place_id")],
)
data class ReminderEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String,
    @ColumnInfo(name = "not_before") val notBefore: Instant?,
    @ColumnInfo(name = "place_id") val placeId: String?,
    @ColumnInfo(name = "place_trigger") val placeTrigger: String?,
    val deadline: Instant?,
    @ColumnInfo(name = "deadline_action") val deadlineAction: String,
    @ColumnInfo(name = "completed_at") val completedAt: Instant?,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant? = null,
    @ColumnInfo(name = "needs_sync") val needsSync: Boolean = true,
    // What this phone has already alerted about. Not part of the Supabase table.
    @ColumnInfo(name = "started_at") val startedAt: Instant? = null,
    @ColumnInfo(name = "deadline_alerted_at") val deadlineAlertedAt: Instant? = null,
    @ColumnInfo(name = "snoozed_until") val snoozedUntil: Instant? = null,
    // "Be there by": all three are set for a trip, none otherwise.
    @ColumnInfo(name = "arrive_by") val arriveBy: Instant? = null,
    @ColumnInfo(name = "travel_mode") val travelMode: String? = null,
    @ColumnInfo(name = "travel_buffer_min") val travelBufferMin: Int? = null,
    // What this phone worked out for a trip. Not part of the Supabase table.
    @ColumnInfo(name = "leave_at") val leaveAt: Instant? = null,
    @ColumnInfo(name = "trip_checked_at") val tripCheckedAt: Instant? = null,
    // "Any Billa" or "any supermarket", instead of place_id. Both are set, or neither.
    @ColumnInfo(name = "store_kind") val storeKind: String? = null,
    @ColumnInfo(name = "store_query") val storeQuery: String? = null,
    // The calendar event on this phone that the reminder came from. Not part of the Supabase table, because event IDs
    // only mean something on this phone. All three are set for a linked reminder, none otherwise.
    @ColumnInfo(name = "calendar_event_id") val calendarEventId: Long? = null,
    @ColumnInfo(name = "calendar_original_begin") val calendarOriginalBegin: Instant? = null,
    @ColumnInfo(name = "calendar_seen_begin") val calendarSeenBegin: Instant? = null,
    // Reminders from before nagging existed nag gently, like new ones.
    @ColumnInfo(defaultValue = "gently") val nag: String = "gently",
    // Not part of the Supabase table.
    @ColumnInfo(name = "shown_at") val shownAt: Instant? = null,
    @ColumnInfo(name = "warned_at") val warnedAt: Instant? = null,
    /** Such as "weekly:TUESDAY". Null when it doesn't repeat. */
    val repeats: String? = null,
    // "Anna's birthday" on "2027-03-03". Both are set, or neither.
    @ColumnInfo(name = "occasion_name") val occasionName: String? = null,
    @ColumnInfo(name = "occasion_date") val occasionDate: LocalDate? = null,
    /** Where a repeating reminder's clock times count, such as "Europe/Vienna". Null when it doesn't repeat. */
    @ColumnInfo(name = "time_zone") val timeZone: String? = null,
)
