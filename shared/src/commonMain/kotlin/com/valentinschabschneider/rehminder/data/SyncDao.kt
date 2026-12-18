package com.valentinschabschneider.rehminder.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Upsert
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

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
    @Query("SELECT (SELECT COUNT(*) FROM places WHERE needs_sync = 1) + (SELECT COUNT(*) FROM reminders WHERE needs_sync = 1)")
    fun observeChangesToUpload(): Flow<Int>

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

    @Query("SELECT * FROM sync_state WHERE user_id = :userId")
    suspend fun state(userId: String): SyncStateEntity?

    @Upsert
    suspend fun saveState(state: SyncStateEntity)

    @Query("SELECT id FROM reminders")
    suspend fun allReminderIds(): List<String>

    // Reminders first, because they refer to places.
    @Query("DELETE FROM reminders")
    suspend fun deleteAllReminders()

    @Query("DELETE FROM places")
    suspend fun deleteAllPlaces()

    @Query("DELETE FROM sync_state")
    suspend fun deleteAllStates()
}
