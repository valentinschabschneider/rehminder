package com.valentinschabschneider.rehminder.sync

import com.valentinschabschneider.rehminder.data.AppDatabase
import com.valentinschabschneider.rehminder.data.PlaceEntity
import com.valentinschabschneider.rehminder.data.ReminderEntity
import com.valentinschabschneider.rehminder.data.SyncStateEntity
import com.valentinschabschneider.rehminder.data.withDatabase
import com.valentinschabschneider.rehminder.domain.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** Syncs the phone's real database with a pretended server. */
class SyncerTest {
    private val t0 = Instant.parse("2026-12-17T20:00:00Z")
    private val uploadedAt = Instant.parse("2026-12-17T21:00:00Z")
    private val clock = FakeClock(Instant.parse("2026-12-18T08:00:00Z"))
    private val vienna = TimeZone.of("Europe/Vienna")
    private val remote = FakeRemote()

    private fun place(id: String = "home", updatedAt: Instant = t0, needsSync: Boolean = true) = PlaceEntity(
        id = id, name = "Home", latitude = 48.1, longitude = 14.9, radiusM = 150,
        createdAt = t0, updatedAt = updatedAt, needsSync = needsSync,
    )

    private fun reminder(id: String = "swim", title: String = "Pack swim bag", updatedAt: Instant = t0, needsSync: Boolean = true) =
        ReminderEntity(
            id = id, title = title, notes = "", notBefore = null, placeId = null, placeTrigger = null,
            deadline = null, deadlineAction = "ring", completedAt = null, createdAt = t0, updatedAt = updatedAt,
            needsSync = needsSync,
        )

    /** As this phone stores it after it alerted. */
    private fun ReminderEntity.alerted() = copy(
        needsSync = false, startedAt = t0, deadlineAlertedAt = t0, snoozedUntil = t0, shownAt = t0, warnedAt = t0,
        leaveAt = t0, tripCheckedAt = t0,
    )

    /** As another phone uploaded it a minute later. */
    private fun ReminderEntity.fromAnotherPhone() = copy(updatedAt = updatedAt + 1.minutes).toRemote().copy(syncedAt = uploadedAt)

    private fun test(block: suspend Phone.() -> Unit) = runTest { withDatabase { Phone(it).block() } }

    private inner class Phone(database: AppDatabase) {
        val dao = database.syncDao()
        val reminderDao = database.reminderDao()
        val results = mutableListOf<SyncResult>()
        private val syncer = Syncer(dao, remote, clock) { vienna }

        suspend fun sync() = syncer.sync("user") { results += it }
        suspend fun stored(id: String = "swim") = assertNotNull(dao.findReminder(id))
    }

    @Test
    fun uploadsChangesPlacesFirstAndMarksThem() = test {
        dao.savePlace(place())
        dao.saveReminder(reminder().copy(placeId = "home", placeTrigger = "arrive"))

        sync()

        assertEquals(listOf("places", "reminders"), remote.uploads.map { it.first })
        assertFalse(dao.hasChangesToUpload())
    }

    @Test
    fun aChangeDuringTheUploadIsUploadedNextTime() = test {
        dao.saveReminder(reminder())
        remote.duringUpload = { dao.saveReminder(reminder(title = "Pack swim bag and towel", updatedAt = t0 + 1.milliseconds)) }

        sync()

        assertTrue(stored().needsSync)
    }

    @Test
    fun aRefusedRowDoesNotHoldBackTheOthersAndStillWaits() = test {
        dao.saveReminder(reminder("bad"))
        dao.saveReminder(reminder("good"))
        remote.refused += "bad"

        sync()

        assertTrue(stored("bad").needsSync)
        assertFalse(stored("good").needsSync)
        assertTrue(dao.hasChangesToUpload())
    }

    @Test
    fun downloadsChangesFromOtherPhones() = test {
        remote.places += place().toRemote().copy(syncedAt = uploadedAt + 1.microseconds)
        remote.reminders += reminder().copy(placeId = "home", placeTrigger = "arrive").toRemote().copy(syncedAt = uploadedAt + 2.microseconds)

        sync()

        assertEquals(listOf(SyncResult(2, emptyList())), results)
        assertEquals("home", stored().placeId)
        assertFalse(stored().needsSync)
        assertEquals(SyncStateEntity("user", "2026-12-17T21:00:00.000001Z", "2026-12-17T21:00:00.000002Z"), dao.state("user"))
    }

    @Test
    fun anotherTitleNotesOrNagKeepsWhatThisPhoneAlerted() = test {
        val local = reminder().copy(deadline = t0 + 1.hours).alerted()
        dao.saveReminder(local)
        remote.reminders += local.copy(title = "Renamed", notes = "Goggles", nag = "hard").fromAnotherPhone()

        sync()

        assertEquals(local.copy(title = "Renamed", notes = "Goggles", nag = "hard", updatedAt = t0 + 1.minutes), stored())
        assertEquals(listOf(SyncResult(1, emptyList())), results)
    }

    @Test
    fun anotherScheduleAlertsAgainAndTakesTheOldNotificationAway() {
        val trip = reminder().copy(placeId = "home", placeTrigger = "arrive", arriveBy = t0, travelMode = "walk", travelBufferMin = 5)
        val store = reminder().copy(storeKind = "chain", storeQuery = "Billa", placeTrigger = "arrive")
        val timed = reminder().copy(notBefore = t0, deadline = t0 + 1.hours)
        val changes = listOf(
            timed to timed.copy(notBefore = t0 + 1.minutes),
            timed to timed.copy(deadline = t0 + 2.hours),
            timed to timed.copy(repeats = "yearly"),
            timed to timed.copy(placeId = "home", placeTrigger = "arrive"),
            timed.copy(placeId = "home", placeTrigger = "arrive") to timed.copy(placeId = "home", placeTrigger = "leave"),
            trip to trip.copy(arriveBy = t0 + 1.hours),
            trip to trip.copy(travelMode = "drive"),
            trip to trip.copy(travelBufferMin = 10),
            store to store.copy(storeQuery = "Spar"),
            store to store.copy(storeKind = "type"),
            timed.copy(completedAt = t0, deadline = null) to timed.copy(deadline = null),
        )
        for ((before, after) in changes) test {
            remote.reminders.clear()
            dao.savePlace(place(needsSync = false))
            dao.saveReminder(before.alerted().copy(calendarEventId = 7, calendarOriginalBegin = t0, calendarSeenBegin = t0))
            remote.reminders += after.fromAnotherPhone()

            sync()

            assertEquals(
                after.copy(
                    updatedAt = t0 + 1.minutes, needsSync = false,
                    calendarEventId = 7, calendarOriginalBegin = t0, calendarSeenBegin = t0,
                ),
                stored(),
            )
            assertEquals(listOf("swim"), results.single().outdatedAlertIds)
        }
    }

    /** Every day from 18:00 to 19:00 in Vienna, first on 15 December. */
    private val daily = reminder().copy(
        notBefore = Instant.parse("2026-12-15T17:00:00Z"), deadline = Instant.parse("2026-12-15T18:00:00Z"),
        repeats = "daily", timeZone = "Europe/Vienna",
    )
    private val dailyToday = daily.copy(
        notBefore = Instant.parse("2026-12-17T17:00:00Z"), deadline = Instant.parse("2026-12-17T18:00:00Z"),
    )

    @Test
    fun aMissedRepeatThatThisPhoneMovedOnKeepsItsAlerts() = test {
        dao.saveReminder(dailyToday.alerted())
        remote.reminders += daily.copy(title = "Renamed").fromAnotherPhone()

        sync()

        assertEquals(dailyToday.alerted().copy(title = "Renamed", updatedAt = t0 + 1.minutes), stored())
        assertEquals(emptyList(), results.single().outdatedAlertIds)
    }

    @Test
    fun aRepeatThatNeitherSideMovedOnStartsAfresh() = test {
        dao.saveReminder(daily.alerted())
        remote.reminders += daily.copy(title = "Renamed").fromAnotherPhone()

        sync()

        assertEquals(dailyToday.copy(title = "Renamed", updatedAt = t0 + 1.minutes, needsSync = false), stored())
        assertEquals(listOf("swim"), results.single().outdatedAlertIds)
    }

    @Test
    fun reopeningElsewhereAfterTheDeadlineDoesNotRing() = test {
        val overdue = reminder(needsSync = false).copy(deadline = t0 + 1.minutes)
        dao.saveReminder(overdue.copy(completedAt = t0))
        remote.reminders += overdue.fromAnotherPhone()

        sync()

        assertEquals(clock.time, stored().deadlineAlertedAt)
    }

    @Test
    fun aRepeatDoneOnAnotherPhoneStopsThisOne() = test {
        dao.saveReminder(dailyToday.alerted())
        remote.reminders += dailyToday.copy(
            notBefore = Instant.parse("2026-12-18T17:00:00Z"), deadline = Instant.parse("2026-12-18T18:00:00Z"),
        ).fromAnotherPhone()

        sync()

        assertNull(stored().startedAt)
        assertEquals(listOf("swim"), results.single().outdatedAlertIds)
    }

    @Test
    fun aRepeatFromAnotherTimeZoneIsCompared() = test {
        dao.saveReminder(dailyToday.alerted())
        // The same clock times, as a phone in London keeps them.
        remote.reminders += dailyToday.copy(
            notBefore = Instant.parse("2026-12-17T18:00:00Z"), deadline = Instant.parse("2026-12-17T19:00:00Z"),
            timeZone = "Europe/London",
        ).fromAnotherPhone()

        sync()

        assertEquals(dailyToday.alerted().copy(updatedAt = t0 + 1.minutes), stored())
        assertEquals(emptyList(), results.single().outdatedAlertIds)
    }

    @Test
    fun whatThisPhoneAlreadyHasIsNotStoredAgain() = test {
        // The server corrected the time, which is more exact there.
        remote.places += place(updatedAt = t0 + 5.microseconds).toRemote().copy(syncedAt = uploadedAt)
        remote.reminders += reminder(updatedAt = t0 + 5.microseconds).toRemote().copy(syncedAt = uploadedAt)

        sync()
        sync()

        assertEquals(listOf(2), results.map { it.downloaded })
    }

    @Test
    fun aNewLocationFromAnotherPhoneIsStored() = test {
        dao.savePlace(place(needsSync = false))
        remote.places += place().copy(latitude = 48.2, locationFetchedAt = t0 + 1.days).toRemote().copy(syncedAt = uploadedAt)

        sync()

        assertEquals(48.2, dao.findPlace("home")?.latitude)
    }

    @Test
    fun aNewerChangeOnThisPhoneIsNotOverwritten() = test {
        dao.saveReminder(reminder(title = "Mine", updatedAt = t0 + 20.milliseconds))
        remote.refused += "swim" // Still waiting for its upload.
        remote.reminders += reminder(title = "Older", updatedAt = t0 + 10.milliseconds).toRemote().copy(syncedAt = uploadedAt)

        sync()

        assertEquals("Mine", stored().title)
    }

    @Test
    fun remindersDoneOrDeletedElsewhereAreReported() = test {
        remote.reminders += reminder("done").toRemote().copy(completedAt = uploadedAt, syncedAt = uploadedAt)
        remote.reminders += reminder("gone").toRemote().copy(deletedAt = uploadedAt, syncedAt = uploadedAt)
        remote.reminders += reminder("open").toRemote().copy(syncedAt = uploadedAt)

        sync()

        assertEquals(listOf("done", "gone"), results.single().outdatedAlertIds)
    }

    @Test
    fun whatWasStoredIsReportedEvenIfTheSyncThenFails() = test {
        remote.places += place().toRemote().copy(syncedAt = uploadedAt)
        remote.failsOnReminders = true

        assertFailsWith<IllegalStateException> { sync() }

        assertEquals(listOf(SyncResult(1, emptyList())), results)
    }

    @Test
    fun aPlaceThisPhoneDoesNotHaveDoesNotStopTheSync() = test {
        remote.reminders += reminder().copy(placeId = "home", placeTrigger = "arrive").toRemote().copy(syncedAt = uploadedAt)
        sync()
        assertEquals("home", stored().placeId)
        assertNotNull(dao.findPlace("home")?.deletedAt)

        remote.places += place().toRemote().copy(syncedAt = uploadedAt)
        sync()
        assertEquals("Home", dao.findPlace("home")?.name)
        assertNull(dao.findPlace("home")?.deletedAt)
    }

    @Test
    fun theNextDownloadStartsShortlyBeforeTheLastOne() = test {
        dao.saveState(SyncStateEntity("user", placesCursor = "2026-12-17T21:00:00.000001+00:00"))

        sync()

        assertEquals("2026-12-17T20:55:00.000001Z", remote.placesAfter.first())
    }

    @Test
    fun whatWasDeletedBeforeTheAccountIsNotUploaded() = test {
        dao.savePlace(place("old").copy(deletedAt = t0))
        dao.saveReminder(reminder("gone").copy(deletedAt = t0))
        dao.saveReminder(reminder())

        sync()

        assertEquals(listOf("reminders" to listOf("swim")), remote.uploads)
        assertNull(dao.findReminder("gone"))
        assertNull(dao.findPlace("old"))
    }

    @Test
    fun deletingDuringTheFirstUploadReachesTheOtherPhones() = test {
        dao.saveReminder(reminder())
        remote.duringUpload = { reminderDao.delete("swim", t0 + 1.minutes) }
        sync()
        remote.duringUpload = {}

        assertNotNull(stored().deletedAt)
        sync()
        assertEquals(2, remote.uploads.size)
    }

    @Test
    fun oldDeletionsAreRemovedOnceUploaded() = test {
        val old = clock.time - 91.days
        val recent = clock.time - 89.days
        dao.saveState(SyncStateEntity("user"))
        dao.savePlace(place("used", needsSync = false).copy(deletedAt = old))
        dao.savePlace(place("unused", needsSync = false).copy(deletedAt = old))
        dao.saveReminder(reminder("old", needsSync = false).copy(deletedAt = old, placeId = "unused", placeTrigger = "arrive"))
        dao.saveReminder(reminder("recent", needsSync = false).copy(deletedAt = recent, placeId = "used", placeTrigger = "arrive"))
        dao.saveReminder(reminder("refused").copy(deletedAt = old))
        dao.saveReminder(reminder("done", needsSync = false).copy(completedAt = old, occasionName = "Anna", occasionDate = LocalDate(2026, 1, 1)))
        remote.refused += "refused"

        sync()

        assertEquals(setOf("recent", "refused", "done"), dao.allReminderIds().toSet())
        assertNotNull(dao.findPlace("used"))
        assertNull(dao.findPlace("unused"))
    }
}

private class FakeRemote : SyncRemote {
    val places = mutableListOf<RemotePlace>()
    val reminders = mutableListOf<RemoteReminder>()
    val uploads = mutableListOf<Pair<String, List<String>>>()
    val refused = mutableSetOf<String>()
    val placesAfter = mutableListOf<String?>()
    var duringUpload: suspend () -> Unit = {}
    var failsOnReminders = false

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

    override suspend fun remindersChangedAfter(after: String?, limit: Int): List<RemoteReminder> {
        check(!failsOnReminders) { "No network" }
        return reminders.filter { after == null || it.syncedAt!! > Instant.parse(after) }.take(limit)
    }
}
