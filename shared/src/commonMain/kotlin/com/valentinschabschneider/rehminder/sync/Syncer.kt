package com.valentinschabschneider.rehminder.sync

import com.valentinschabschneider.rehminder.data.PlaceEntity
import com.valentinschabschneider.rehminder.data.ReminderEntity
import com.valentinschabschneider.rehminder.data.SyncDao
import com.valentinschabschneider.rehminder.data.SyncStateEntity
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** The account's tables on the server. */
interface SyncRemote {
    /** Adds or changes rows. The server keeps a row's newer version if this one is older. */
    suspend fun uploadPlaces(places: List<RemotePlace>)
    suspend fun uploadReminders(reminders: List<RemoteReminder>)

    /** Rows the server stored after [after], oldest first. All rows if [after] is null. */
    suspend fun placesChangedAfter(after: String?, limit: Int): List<RemotePlace>
    suspend fun remindersChangedAfter(after: String?, limit: Int): List<RemoteReminder>
}

/** Raised by [SyncRemote] when the server refused rows, as opposed to not being reachable. */
class RejectedByServer(cause: Throwable) : Exception(cause)

/** What a sync changed on this phone. */
data class SyncResult(
    val downloaded: Int,
    /** Reminders that were deleted, done or rescheduled on another phone, so their notifications can go away here. */
    val outdatedAlertIds: List<String>,
)

/**
 * Uploads what changed on this phone, then downloads what changed elsewhere. The later change wins for a
 * whole row: here by comparing updated_at, on the server by its trigger.
 */
class Syncer(
    private val dao: SyncDao,
    private val remote: SyncRemote,
    private val clock: Clock = Clock.System,
    /** Where a repeating reminder's clock times count on this phone. */
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /**
     * [onDownloaded] hears about everything that was stored, also when the sync then fails or is cancelled: what is
     * stored isn't downloaded again, so nothing else would tell the app.
     */
    suspend fun sync(userId: String, onDownloaded: (SyncResult) -> Unit) {
        // Before the upload, so that deleting something in the meantime leaves a mark for the other phones.
        val state = dao.startSyncing(userId)
        upload()
        val outdated = mutableListOf<String>()
        var downloaded = 0
        try {
            download(state) { outdatedId ->
                downloaded++
                outdatedId?.let(outdated::add)
            }
        } finally {
            if (downloaded > 0) onDownloaded(SyncResult(downloaded, outdated))
        }
        dao.removeOldDeletions(before = clock.now() - KEEP_DELETIONS)
    }

    private suspend fun upload() {
        // Places first, because reminders refer to them.
        val places = dao.placesToUpload()
        uploadEach(places, { remote.uploadPlaces(it.map { place -> place.toRemote() }) }) {
            dao.markPlaceUploaded(it.id, it.updatedAt, it.locationFetchedAt)
        }
        val reminders = dao.remindersToUpload()
        uploadEach(reminders, { remote.uploadReminders(it.map { reminder -> reminder.toRemote() }) }) {
            dao.markReminderUploaded(it.id, it.updatedAt)
        }
    }

    /**
     * Uploads in batches. If the server refuses a batch, its rows go one by one, so that a single row it
     * refuses can't hold back all the others. That row stays marked and is tried again next time.
     */
    private suspend fun <T> uploadEach(rows: List<T>, send: suspend (List<T>) -> Unit, uploaded: suspend (T) -> Unit) {
        for (batch in rows.chunked(BATCH)) {
            try {
                send(batch)
                batch.forEach { uploaded(it) }
            } catch (_: RejectedByServer) {
                for (row in batch) {
                    try {
                        send(listOf(row))
                        uploaded(row)
                    } catch (_: RejectedByServer) {
                        // Skipped until the row changes or the server accepts it.
                    }
                }
            }
        }
    }

    /** Calls [stored] for every row it stores, with the reminder's ID if its notification no longer fits. */
    private suspend fun download(from: SyncStateEntity, stored: (outdatedId: String?) -> Unit) {
        var state = from

        var after = state.placesCursor.rewound()
        while (true) {
            val page = remote.placesChangedAfter(after, BATCH)
            for (row in page) {
                dao.changePlace(row.id) { local ->
                    row.toEntity().takeIf { it.replaces(local) }?.also { stored(null) }
                }
            }
            after = page.lastOrNull()?.syncedAt?.toString() ?: break
            state = state.copy(placesCursor = after)
            dao.saveState(state)
            if (page.size < BATCH) break
        }

        after = state.remindersCursor.rewound()
        while (true) {
            val page = remote.remindersChangedAfter(after, BATCH)
            for (row in page) {
                dao.changeReminder(row.id) { local ->
                    if (!row.replaces(local)) return@changeReminder null
                    row.toEntity(local, clock.now(), zone()).also { new ->
                        val outdated = new.deletedAt != null || new.completedAt != null ||
                            local != null && new.outdatesAlertsOf(local)
                        stored(row.id.takeIf { outdated })
                    }
                }
            }
            after = page.lastOrNull()?.syncedAt?.toString() ?: break
            state = state.copy(remindersCursor = after)
            dao.saveState(state)
            if (page.size < BATCH) break
        }
    }

    /** False for a row that this phone already has. A new location doesn't change updated_at. */
    private fun PlaceEntity.replaces(local: PlaceEntity?) = when {
        local == null -> true
        local.needsSync -> local.updatedAt < updatedAt
        else -> local.updatedAt != updatedAt || local.locationFetchedAt != locationFetchedAt
    }

    private fun RemoteReminder.replaces(local: ReminderEntity?) = when {
        local == null -> true
        local.needsSync -> local.updatedAt < updatedAt.inMillis()
        else -> local.updatedAt != updatedAt.inMillis()
    }

    private companion object {
        const val BATCH = 500

        /** How long other phones have to learn about a deletion. The server keeps it as long. */
        val KEEP_DELETIONS = 90.days

        /**
         * A write the server started earlier can become visible after a later one. Going back a few minutes
         * catches it. Rows seen twice change nothing.
         */
        val OVERLAP = 5.minutes

        fun String?.rewound(): String? = this?.let { (Instant.parse(it) - OVERLAP).toString() }
    }
}
