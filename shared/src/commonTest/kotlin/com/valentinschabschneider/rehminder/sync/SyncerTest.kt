package com.valentinschabschneider.rehminder.sync

import com.valentinschabschneider.rehminder.data.PlaceEntity
import com.valentinschabschneider.rehminder.data.ReminderEntity
import com.valentinschabschneider.rehminder.data.SyncDao
import com.valentinschabschneider.rehminder.data.SyncStateEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest

class SyncerTest {
    private val t0 = Instant.parse("2026-12-17T20:00:00Z")
    private val dao = FakeSyncDao()
    private val remote = FakeRemote()
    private val syncer = Syncer(dao, remote)

    private fun place(id: String = "home", updatedAt: Instant = t0, needsSync: Boolean = true) = PlaceEntity(
        id = id, name = "Home", latitude = 48.1, longitude = 14.9, radiusM = 150,
        createdAt = t0, updatedAt = updatedAt, needsSync = needsSync,
    )

    private fun reminder(id: String = "swim", title: String = "Pack swim bag", updatedAt: Instant = t0, needsSync: Boolean = true) =
        ReminderEntity(
            id = id, title = title, notes = "", notBefore = null, placeId = "home", placeTrigger = "arrive",
            deadline = null, deadlineAction = "ring", completedAt = null, createdAt = t0, updatedAt = updatedAt,
            needsSync = needsSync,
        )

    @Test
    fun uploadsChangesPlacesFirstAndMarksThem() = runTest {
        dao.places["home"] = place()
        dao.reminders["swim"] = reminder()

        syncer.sync("user")

        assertEquals(listOf("places", "reminders"), remote.uploads.map { it.first })
        assertFalse(dao.places.getValue("home").needsSync)
        assertFalse(dao.reminders.getValue("swim").needsSync)
    }

    @Test
    fun aChangeDuringTheUploadIsUploadedNextTime() = runTest {
        dao.reminders["swim"] = reminder()
        remote.duringUpload = { dao.reminders["swim"] = reminder(title = "Pack swim bag and towel", updatedAt = t0 + 1.milliseconds) }

        syncer.sync("user")

        assertTrue(dao.reminders.getValue("swim").needsSync)
    }

    @Test
    fun aRefusedRowDoesNotHoldBackTheOthers() = runTest {
        dao.reminders["bad"] = reminder("bad")
        dao.reminders["good"] = reminder("good")
        remote.refused += "bad"

        syncer.sync("user")

        assertTrue(dao.reminders.getValue("bad").needsSync)
        assertFalse(dao.reminders.getValue("good").needsSync)
    }

    @Test
    fun downloadsChangesFromOtherPhonesAndKeepsWhatThisPhoneAlerted() = runTest {
        dao.places["home"] = place(needsSync = false)
        dao.reminders["swim"] = reminder(needsSync = false).copy(startedAt = t0 + 5.milliseconds)
        remote.places += place(needsSync = false).toRemote().copy(syncedAt = Instant.parse("2026-12-17T21:00:00.000001+00:00"))
        remote.reminders += reminder(title = "Renamed", updatedAt = t0 + 10.milliseconds, needsSync = false).toRemote()
            .copy(syncedAt = Instant.parse("2026-12-17T21:00:00.000002+00:00"))

        val result = syncer.sync("user")

        assertEquals(2, result.downloaded)
        val local = dao.reminders.getValue("swim")
        assertEquals("Renamed", local.title)
        assertEquals(t0 + 5.milliseconds, local.startedAt)
        assertFalse(local.needsSync)
        assertEquals(SyncStateEntity("user", "2026-12-17T21:00:00.000001Z", "2026-12-17T21:00:00.000002Z"), dao.state)
    }

    @Test
    fun aNewerChangeOnThisPhoneIsNotOverwritten() = runTest {
        dao.reminders["swim"] = reminder(title = "Mine", updatedAt = t0 + 20.milliseconds)
        remote.refused += "swim" // Still waiting for its upload.
        remote.reminders += reminder(title = "Older", updatedAt = t0 + 10.milliseconds).toRemote().copy(syncedAt = Instant.parse("2026-12-17T21:00:00Z"))

        syncer.sync("user")

        assertEquals("Mine", dao.reminders.getValue("swim").title)
    }

    @Test
    fun remindersDoneOrDeletedElsewhereAreReported() = runTest {
        remote.reminders += reminder("done").toRemote().copy(completedAt = Instant.parse("2026-12-17T21:00:00Z"), syncedAt = Instant.parse("2026-12-17T21:00:00Z"))
        remote.reminders += reminder("gone").toRemote().copy(deletedAt = Instant.parse("2026-12-17T21:00:00Z"), syncedAt = Instant.parse("2026-12-17T21:00:01Z"))
        remote.reminders += reminder("open").toRemote().copy(syncedAt = Instant.parse("2026-12-17T21:00:02Z"))

        assertEquals(listOf("done", "gone"), syncer.sync("user").closedReminderIds)
    }

    @Test
    fun theNextDownloadStartsShortlyBeforeTheLastOne() = runTest {
        dao.state = SyncStateEntity("user", placesCursor = "2026-12-17T21:00:00.000001+00:00")

        syncer.sync("user")

        assertEquals("2026-12-17T20:55:00.000001Z", remote.placesAfter.first())
    }
}

private class FakeRemote : SyncRemote {
    val places = mutableListOf<RemotePlace>()
    val reminders = mutableListOf<RemoteReminder>()
    val uploads = mutableListOf<Pair<String, List<String>>>()
    val refused = mutableSetOf<String>()
    val placesAfter = mutableListOf<String?>()
    var duringUpload: () -> Unit = {}

    override suspend fun uploadPlaces(places: List<RemotePlace>) {
        if (places.any { it.id in refused }) throw RejectedByServer(Exception())
        uploads += "places" to places.map { it.id }
    }

    override suspend fun uploadReminders(reminders: List<RemoteReminder>) {
        if (reminders.any { it.id in refused }) throw RejectedByServer(Exception())
        duringUpload()
        uploads += "reminders" to reminders.map { it.id }
    }

    override suspend fun placesChangedAfter(after: String?, limit: Int): List<RemotePlace> {
        placesAfter += after
        return places.filter { after == null || it.syncedAt!! > Instant.parse(after) }.take(limit)
    }

    override suspend fun remindersChangedAfter(after: String?, limit: Int): List<RemoteReminder> =
        reminders.filter { after == null || it.syncedAt!! > Instant.parse(after) }.take(limit)
}

private class FakeSyncDao : SyncDao {
    val places = linkedMapOf<String, PlaceEntity>()
    val reminders = linkedMapOf<String, ReminderEntity>()
    var state: SyncStateEntity? = null
    private val changes = MutableStateFlow(0)

    override fun observeChangesToUpload() = changes.map { places.values.count { it.needsSync } + reminders.values.count { it.needsSync } }
    override suspend fun placesToUpload() = places.values.filter { it.needsSync }
    override suspend fun remindersToUpload() = reminders.values.filter { it.needsSync }

    override suspend fun markPlaceUploaded(id: String, updatedAt: Instant, locationFetchedAt: Instant?) {
        val place = places[id] ?: return
        if (place.updatedAt == updatedAt && place.locationFetchedAt == locationFetchedAt) places[id] = place.copy(needsSync = false)
    }

    override suspend fun markReminderUploaded(id: String, updatedAt: Instant) {
        val reminder = reminders[id] ?: return
        if (reminder.updatedAt == updatedAt) reminders[id] = reminder.copy(needsSync = false)
    }

    override suspend fun findPlace(id: String) = places[id]
    override suspend fun findReminder(id: String) = reminders[id]
    override suspend fun savePlace(place: PlaceEntity) { places[place.id] = place }
    override suspend fun saveReminder(reminder: ReminderEntity) { reminders[reminder.id] = reminder }
    override suspend fun state(userId: String) = state?.takeIf { it.userId == userId }
    override suspend fun saveState(state: SyncStateEntity) { this.state = state }
    override suspend fun allReminderIds() = reminders.keys.toList()
    override suspend fun deleteAllReminders() = reminders.clear()
    override suspend fun deleteAllPlaces() = places.clear()
    override suspend fun deleteAllStates() { state = null }
}
