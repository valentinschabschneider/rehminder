package com.valentinschabschneider.rehminder.sync

import com.valentinschabschneider.rehminder.data.PlaceEntity
import com.valentinschabschneider.rehminder.data.SyncDao
import com.valentinschabschneider.rehminder.data.SyncStateEntity
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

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
    /** Reminders that were deleted or done on another phone, so their alerts can go away here. */
    val closedReminderIds: List<String>,
)

/**
 * Uploads what changed on this phone, then downloads what changed elsewhere. The later change wins for a
 * whole row: here by comparing updated_at, on the server by its trigger.
 */
class Syncer(private val dao: SyncDao, private val remote: SyncRemote) {
    suspend fun sync(userId: String): SyncResult {
        upload()
        return download(userId)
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

    private suspend fun download(userId: String): SyncResult {
        var state = dao.state(userId) ?: SyncStateEntity(userId)
        var downloaded = 0
        val closed = mutableListOf<String>()

        var after = state.placesCursor.rewound()
        while (true) {
            val page = remote.placesChangedAfter(after, BATCH)
            for (row in page) {
                val local = dao.findPlace(row.id)
                if (local.keepsLocalChange(row.updatedAt)) continue
                dao.savePlace(row.toEntity())
                downloaded++
            }
            after = page.lastOrNull()?.syncedAt ?: break
            state = state.copy(placesCursor = after)
            dao.saveState(state)
            if (page.size < BATCH) break
        }

        after = state.remindersCursor.rewound()
        while (true) {
            val page = remote.remindersChangedAfter(after, BATCH)
            for (row in page) {
                val local = dao.findReminder(row.id)
                if (local != null && local.needsSync && local.updatedAt >= row.updatedAt.toMillis()) continue
                dao.saveReminder(row.toEntity(local))
                downloaded++
                if (row.deletedAt != null || row.completedAt != null) closed += row.id
            }
            after = page.lastOrNull()?.syncedAt ?: break
            state = state.copy(remindersCursor = after)
            dao.saveState(state)
            if (page.size < BATCH) break
        }

        return SyncResult(downloaded, closed)
    }

    private fun PlaceEntity?.keepsLocalChange(remoteUpdatedAt: String) =
        this != null && needsSync && updatedAt >= remoteUpdatedAt.toMillis()

    private companion object {
        const val BATCH = 500

        /**
         * A write the server started earlier can become visible after a later one. Going back a few minutes
         * catches it. Rows seen twice change nothing.
         */
        val OVERLAP = 5.minutes

        fun String?.rewound(): String? = this?.let { (Instant.parse(it) - OVERLAP).toString() }

        fun String.toMillis() = Instant.parse(this).toEpochMilliseconds()
    }
}
