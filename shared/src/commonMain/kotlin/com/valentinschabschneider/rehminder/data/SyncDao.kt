package com.valentinschabschneider.rehminder.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import com.valentinschabschneider.rehminder.domain.DEFAULT_RADIUS_M
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/** Stands in for a deleted name or title, as in the queries of [ReminderDao]. The server refuses empty ones. */
internal const val DELETED_TEXT = "-"

/**
 * How far this phone has downloaded the changes of an account. The cursors are the server's synced_at
 * of the last row received, kept as text so that no precision is lost.
 */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "places_cursor") val placesCursor: String? = null,
    @ColumnInfo(name = "reminders_cursor") val remindersCursor: String? = null,
)

/** What the sync with Supabase needs from the phone's database. */
@Dao
interface SyncDao {
    /** One text for each change that waits for its upload. Changing the same row again gives another text. */
    @Query(
        """
        SELECT id || ' ' || updated_at || ' ' || COALESCE(location_fetched_at, '') FROM places WHERE needs_sync = 1
        UNION ALL
        SELECT id || ' ' || updated_at FROM reminders WHERE needs_sync = 1
        """,
    )
    fun observeChangesToUpload(): Flow<List<String>>

    @Query("SELECT EXISTS (SELECT 1 FROM places WHERE needs_sync = 1) OR EXISTS (SELECT 1 FROM reminders WHERE needs_sync = 1)")
    suspend fun hasChangesToUpload(): Boolean

    @Query("SELECT * FROM places WHERE needs_sync = 1")
    suspend fun placesToUpload(): List<PlaceEntity>

    @Query("SELECT * FROM reminders WHERE needs_sync = 1")
    suspend fun remindersToUpload(): List<ReminderEntity>

    /** Only if the place didn't change while it was uploaded. A new location doesn't change updated_at. */
    @Query(
        """
        UPDATE places SET needs_sync = 0
        WHERE id = :id AND updated_at = :updatedAt AND location_fetched_at IS :locationFetchedAt
        """,
    )
    suspend fun markPlaceUploaded(id: String, updatedAt: Instant, locationFetchedAt: Instant?)

    /** Only if the reminder didn't change while it was uploaded. */
    @Query("UPDATE reminders SET needs_sync = 0 WHERE id = :id AND updated_at = :updatedAt")
    suspend fun markReminderUploaded(id: String, updatedAt: Instant)

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun findPlace(id: String): PlaceEntity?

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun findReminder(id: String): ReminderEntity?

    @Upsert
    suspend fun savePlace(place: PlaceEntity)

    @Upsert
    suspend fun saveReminder(reminder: ReminderEntity)

    /** Reads and saves in one step, so that a change by the user in between isn't lost. Null from [change] keeps the row. */
    @Transaction
    suspend fun changePlace(id: String, change: (PlaceEntity?) -> PlaceEntity?) {
        change(findPlace(id))?.let { savePlace(it) }
    }

    /** Like [changePlace]. */
    @Transaction
    suspend fun changeReminder(id: String, change: (ReminderEntity?) -> ReminderEntity?) {
        val reminder = change(findReminder(id)) ?: return
        val placeId = reminder.placeId
        // This phone may not have the place: it was deleted long ago, or comes with the next sync. The reminder has to
        // refer to something, and a place that does arrive replaces this one.
        if (placeId != null && findPlace(placeId) == null) savePlace(missingPlace(placeId, reminder.updatedAt))
        saveReminder(reminder)
    }

    @Query("SELECT * FROM sync_state WHERE user_id = :userId")
    suspend fun state(userId: String): SyncStateEntity?

    @Upsert
    suspend fun saveState(state: SyncStateEntity)

    /**
     * From now on, deleting something leaves a mark for the other phones. What was deleted before the account knew
     * about it is nobody else's business.
     */
    @Transaction
    suspend fun startSyncing(userId: String): SyncStateEntity {
        state(userId)?.let { return it }
        removeDeletedReminders()
        removeDeletedPlaces()
        return SyncStateEntity(userId).also { saveState(it) }
    }

    /** Removes the marks of deletions from before [before] that the server already has. */
    @Transaction
    suspend fun removeOldDeletions(before: Instant) {
        removeUploadedReminderDeletions(before)
        removeUploadedPlaceDeletions(before)
    }

    /** The account is gone and everything on the phone stays. Another account would get all of it. */
    @Transaction
    suspend fun keepWithoutAccount() {
        removeDeletedReminders()
        removeDeletedPlaces()
        markAllRemindersChanged()
        markAllPlacesChanged()
        deleteAllStates()
    }

    @Transaction
    suspend fun deleteEverything() {
        // Reminders first, because they refer to places.
        deleteAllReminders()
        deleteAllPlaces()
        deleteAllStates()
    }

    @Query("DELETE FROM reminders WHERE deleted_at IS NOT NULL")
    suspend fun removeDeletedReminders()

    @Query(
        """
        DELETE FROM places WHERE deleted_at IS NOT NULL
        AND id NOT IN (SELECT place_id FROM reminders WHERE place_id IS NOT NULL)
        """,
    )
    suspend fun removeDeletedPlaces()

    @Query("DELETE FROM reminders WHERE deleted_at < :before AND needs_sync = 0")
    suspend fun removeUploadedReminderDeletions(before: Instant)

    @Query(
        """
        DELETE FROM places WHERE deleted_at < :before AND needs_sync = 0
        AND id NOT IN (SELECT place_id FROM reminders WHERE place_id IS NOT NULL)
        """,
    )
    suspend fun removeUploadedPlaceDeletions(before: Instant)

    @Query("UPDATE reminders SET needs_sync = 1")
    suspend fun markAllRemindersChanged()

    @Query("UPDATE places SET needs_sync = 1")
    suspend fun markAllPlacesChanged()

    @Query("SELECT id FROM reminders")
    suspend fun allReminderIds(): List<String>

    @Query("DELETE FROM reminders")
    suspend fun deleteAllReminders()

    @Query("DELETE FROM places")
    suspend fun deleteAllPlaces()

    @Query("DELETE FROM sync_state")
    suspend fun deleteAllStates()
}

private fun missingPlace(id: String, deletedAt: Instant) = PlaceEntity(
    id = id,
    name = DELETED_TEXT,
    latitude = 0.0,
    longitude = 0.0,
    radiusM = DEFAULT_RADIUS_M,
    createdAt = deletedAt,
    updatedAt = Instant.fromEpochMilliseconds(0),
    deletedAt = deletedAt,
    needsSync = false,
)
