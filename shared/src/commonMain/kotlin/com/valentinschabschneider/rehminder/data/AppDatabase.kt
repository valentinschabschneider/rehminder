package com.valentinschabschneider.rehminder.data

import androidx.room3.AutoMigration
import androidx.room3.ColumnTypeConverter
import androidx.room3.ColumnTypeConverters
import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.Transaction
import androidx.room3.Upsert
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

internal const val DATABASE_NAME = "rehminder.db"

@Database(
    entities = [PlaceEntity::class, ReminderEntity::class, SyncStateEntity::class],
    version = 9,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
    ],
)
@ColumnTypeConverters(Converters::class)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun reminderDao(): ReminderDao
    abstract fun syncDao(): SyncDao
}

/** SQLite has no type for times. Milliseconds in UTC sort and compare correctly in queries. */
internal class Converters {
    @ColumnTypeConverter
    fun toInstant(millis: Long?): Instant? = millis?.let(Instant::fromEpochMilliseconds)

    @ColumnTypeConverter
    fun fromInstant(time: Instant?): Long? = time?.toEpochMilliseconds()

    @ColumnTypeConverter
    fun toDate(text: String?): LocalDate? = text?.let(LocalDate::parse)

    @ColumnTypeConverter
    fun fromDate(date: LocalDate?): String? = date?.toString()
}

// Room generates the implementation for each platform.
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

internal fun RoomDatabase.Builder<AppDatabase>.buildAppDatabase(): AppDatabase =
    setDriver(BundledSQLiteDriver()).build()

@Dao
interface ReminderDao {
    @Query(
        """
        SELECT * FROM reminders WHERE deleted_at IS NULL
        ORDER BY completed_at IS NOT NULL, deadline IS NULL, deadline, created_at
        """,
    )
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM places WHERE deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    fun observePlaces(): Flow<List<PlaceEntity>>

    @Query("SELECT COUNT(*) FROM places WHERE id = :id")
    suspend fun countPlaces(id: String): Int

    /** How the most recently changed trip travels. */
    @Query(
        """
        SELECT travel_mode FROM reminders
        WHERE travel_mode IS NOT NULL AND deleted_at IS NULL
        ORDER BY updated_at DESC LIMIT 1
        """,
    )
    suspend fun lastTravelMode(): String?

    @Query("SELECT created_at FROM reminders WHERE id = :id")
    suspend fun createdAt(id: String): Instant?

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun find(id: String): ReminderEntity?

    @Upsert
    suspend fun save(reminder: ReminderEntity)

    /** Reads and saves in one step, so that a download in between isn't lost. */
    @Transaction
    suspend fun change(id: String, transform: (ReminderEntity) -> ReminderEntity) {
        find(id)?.let { save(transform(it)) }
    }

    @Query("UPDATE reminders SET completed_at = :completedAt, updated_at = :now, needs_sync = 1 WHERE id = :id")
    suspend fun setCompleted(id: String, completedAt: Instant?, now: Instant)

    /** With an account, a mark without the content stays, so that the other phones learn about the deletion. */
    @Transaction
    suspend fun delete(id: String, now: Instant) {
        markDeleted(id, now)
        removeDeletedWithoutAccount()
    }

    // The place, the store and the times stay, because the server checks them together.
    @Query(
        """
        UPDATE reminders
        SET title = '-', notes = '', occasion_name = NULL, occasion_date = NULL,
            deleted_at = :now, updated_at = :now, needs_sync = 1
        WHERE id = :id
        """,
    )
    suspend fun markDeleted(id: String, now: Instant)

    /** Without an account there is nobody to tell, so what is marked as deleted goes for good. */
    @Transaction
    suspend fun removeDeletedWithoutAccount() {
        if (hasAccount()) return
        removeDeletedReminders()
        removeDeletedPlaces()
    }

    /** True from the first sync until the sign-out. */
    @Query("SELECT EXISTS (SELECT 1 FROM sync_state)")
    suspend fun hasAccount(): Boolean

    @Query("DELETE FROM reminders WHERE deleted_at IS NOT NULL")
    suspend fun removeDeletedReminders()

    /** A deleted place that a reminder still refers to has no content any more. It goes with the reminder. */
    @Query(
        """
        DELETE FROM places WHERE deleted_at IS NOT NULL
        AND id NOT IN (SELECT place_id FROM reminders WHERE place_id IS NOT NULL)
        """,
    )
    suspend fun removeDeletedPlaces()

    @Query(
        """
        UPDATE reminders
        SET started_at = :startedAt, deadline_alerted_at = :deadlineAlertedAt, snoozed_until = :snoozedUntil,
            leave_at = :leaveAt, trip_checked_at = :tripCheckedAt, shown_at = :shownAt, warned_at = :warnedAt
        WHERE id = :id
        """,
    )
    suspend fun setAlerts(
        id: String,
        startedAt: Instant?,
        deadlineAlertedAt: Instant?,
        snoozedUntil: Instant?,
        leaveAt: Instant?,
        tripCheckedAt: Instant?,
        shownAt: Instant?,
        warnedAt: Instant?,
    )

    @Insert
    suspend fun insertPlace(place: PlaceEntity)

    /** Like [delete]. */
    @Transaction
    suspend fun deletePlace(id: String, now: Instant) {
        markPlaceDeleted(id, now)
        removeDeletedWithoutAccount()
    }

    @Query(
        """
        UPDATE places
        SET name = '-', latitude = 0, longitude = 0, google_place_id = NULL, address = NULL, location_fetched_at = NULL,
            deleted_at = :now, updated_at = :now, needs_sync = 1
        WHERE id = :id
        """,
    )
    suspend fun markPlaceDeleted(id: String, now: Instant)

    /** A one-time place goes away when its reminder is deleted or uses another place. */
    @Transaction
    suspend fun deleteUnusedOneTimePlaces(now: Instant) {
        markUnusedOneTimePlacesDeleted(now)
        removeDeletedWithoutAccount()
    }

    @Query(
        """
        UPDATE places
        SET name = '-', latitude = 0, longitude = 0, google_place_id = NULL, address = NULL, location_fetched_at = NULL,
            deleted_at = :now, updated_at = :now, needs_sync = 1
        WHERE is_saved = 0 AND deleted_at IS NULL
        AND id NOT IN (SELECT place_id FROM reminders WHERE deleted_at IS NULL AND place_id IS NOT NULL)
        """,
    )
    suspend fun markUnusedOneTimePlacesDeleted(now: Instant)

    // Not a change by the user, so updated_at stays and a rename on another phone still wins.
    @Query(
        """
        UPDATE places
        SET latitude = :latitude, longitude = :longitude, address = :address, location_fetched_at = :fetchedAt,
            needs_sync = 1
        WHERE id = :id AND deleted_at IS NULL
        """,
    )
    suspend fun setLocation(id: String, latitude: Double, longitude: Double, address: String?, fetchedAt: Instant)
}
