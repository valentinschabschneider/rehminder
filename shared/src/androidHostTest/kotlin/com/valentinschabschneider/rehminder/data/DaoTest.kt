package com.valentinschabschneider.rehminder.data

import com.valentinschabschneider.rehminder.domain.FakeClock
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.Place
import com.valentinschabschneider.rehminder.domain.Reminder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/** The queries of [ReminderDao] and [SyncDao] on a real database. */
class DaoTest {
    private val t0 = Instant.parse("2026-12-17T20:00:00Z")
    private val later = t0 + 1.hours

    private val home = PlaceEntity(
        id = "home", name = "Home", latitude = 48.1, longitude = 14.9, radiusM = 150, createdAt = t0, updatedAt = t0,
        googlePlaceId = "ChIJhome", address = "Hauptplatz 1", locationFetchedAt = t0,
    )
    private val birthday = ReminderEntity(
        id = "gift", title = "Buy a gift", notes = "Something blue", notBefore = t0, placeId = "home", placeTrigger = "arrive",
        deadline = later, deadlineAction = "ring", completedAt = null, createdAt = t0, updatedAt = t0,
        repeats = "yearly", occasionName = "Anna's birthday", occasionDate = LocalDate(2026, 12, 20), timeZone = "Europe/Vienna",
    )

    private fun test(block: suspend Phone.() -> Unit) = runTest { withDatabase { Phone(it).block() } }

    private inner class Phone(database: AppDatabase) {
        val dao = database.reminderDao()
        val sync = database.syncDao()
        val repository = ReminderRepository(dao, FakeClock(later))

        suspend fun signIn() = sync.saveState(SyncStateEntity("user"))
    }

    @Test
    fun everyColumnIsStored() = test {
        val full = birthday.copy(
            completedAt = t0, deletedAt = t0, startedAt = t0, deadlineAlertedAt = t0, snoozedUntil = t0, leaveAt = t0,
            tripCheckedAt = t0, shownAt = t0, warnedAt = t0, calendarEventId = 7, calendarOriginalBegin = t0,
            calendarSeenBegin = t0, nag = "hard",
        )
        dao.insertPlace(home)
        dao.save(full)
        assertEquals(full, dao.find("gift"))
        assertEquals(home, sync.findPlace("home"))
    }

    @Test
    fun openRemindersComeFirstAndThenTheEarliestDeadline() = test {
        val plain = birthday.copy(placeId = null, placeTrigger = null)
        dao.save(plain.copy(id = "done", completedAt = t0))
        dao.save(plain.copy(id = "without", deadline = null))
        dao.save(plain.copy(id = "late", deadline = later + 1.days))
        dao.save(plain.copy(id = "soon"))
        dao.save(plain.copy(id = "deleted", deletedAt = t0))
        assertEquals(listOf("soon", "late", "without", "done"), dao.observeReminders().first().map { it.id })
    }

    @Test
    fun withoutAnAccountNothingIsLeftOfWhatIsDeleted() = test {
        dao.insertPlace(home.copy(isSaved = false))
        dao.save(birthday)

        repository.delete("gift")

        assertNull(dao.find("gift"))
        assertNull(sync.findPlace("home"))
    }

    @Test
    fun withAnAccountADeletedReminderLosesItsContent() = test {
        signIn()
        dao.insertPlace(home.copy(needsSync = false))
        dao.save(birthday.copy(needsSync = false))

        repository.delete("gift")

        val expected = birthday.copy(
            title = "-", notes = "", occasionName = null, occasionDate = null, deletedAt = later, updatedAt = later, needsSync = true,
        )
        assertEquals(expected, dao.find("gift"))
        assertEquals(home.copy(needsSync = false), sync.findPlace("home"), "Saved places stay")
    }

    @Test
    fun withAnAccountADeletedPlaceLosesItsContent() = test {
        signIn()
        val blank = home.copy(
            name = "-", latitude = 0.0, longitude = 0.0, googlePlaceId = null, address = null, locationFetchedAt = null,
            deletedAt = later, updatedAt = later,
        )
        dao.insertPlace(home)
        repository.deletePlace("home")
        assertEquals(blank, sync.findPlace("home"))

        dao.insertPlace(home.copy(id = "once", isSaved = false))
        dao.deleteUnusedOneTimePlaces(later)
        assertEquals(blank.copy(id = "once", isSaved = false), sync.findPlace("once"))

        dao.setLocation("home", 48.1, 14.9, "Hauptplatz 1", later)
        assertEquals(blank, sync.findPlace("home"), "A lookup that comes back late doesn't fill it again")
    }

    @Test
    fun aDeletedPlaceThatAReminderStillUsesGoesWithTheReminder() = test {
        dao.insertPlace(home)
        dao.save(birthday.copy(completedAt = t0))

        repository.deletePlace("home")
        assertEquals("-", sync.findPlace("home")?.name)
        assertEquals("gift", repository.reminders.first().single().id)
        assertEquals(emptyList(), repository.places.first())

        repository.delete("gift")
        assertNull(sync.findPlace("home"))
    }

    @Test
    fun theFirstSyncForgetsOldDeletionsAndLaterOnesKeepThem() = test {
        dao.save(birthday.copy(id = "old", placeId = null, placeTrigger = null, deletedAt = t0))
        assertFalse(dao.hasAccount())

        assertEquals(SyncStateEntity("user"), sync.startSyncing("user"))
        assertNull(dao.find("old"))
        assertTrue(dao.hasAccount())

        sync.saveState(SyncStateEntity("user", "1", "2"))
        dao.save(birthday.copy(id = "new", placeId = null, placeTrigger = null, deletedAt = t0))
        assertEquals(SyncStateEntity("user", "1", "2"), sync.startSyncing("user"))
        assertNotNull(dao.find("new"))
    }

    @Test
    fun withoutTheAccountEverythingWaitsForAnotherOne() = test {
        signIn()
        dao.insertPlace(home.copy(needsSync = false))
        dao.insertPlace(home.copy(id = "gone", deletedAt = t0))
        dao.save(birthday.copy(needsSync = false, startedAt = t0))
        dao.save(birthday.copy(id = "deleted", placeId = "gone", deletedAt = t0))

        sync.keepWithoutAccount()

        assertEquals(listOf(home), sync.placesToUpload())
        assertEquals(listOf(birthday.copy(startedAt = t0)), sync.remindersToUpload())
        assertEquals(listOf("gift"), sync.allReminderIds())
        assertNull(sync.findPlace("gone"))
        assertFalse(dao.hasAccount())
    }

    @Test
    fun signingOutRemovesEverything() = test {
        signIn()
        dao.insertPlace(home)
        dao.save(birthday)
        sync.deleteEverything()
        assertEquals(emptyList(), sync.allReminderIds())
        assertNull(sync.findPlace("home"))
        assertFalse(dao.hasAccount())
    }

    @Test
    fun onlyTheUploadedVersionCountsAsUploaded() = test {
        dao.insertPlace(home)
        dao.save(birthday)
        assertEquals(2, sync.observeChangesToUpload().first().size)

        sync.markPlaceUploaded("home", t0, locationFetchedAt = null)
        sync.markReminderUploaded("gift", t0 + 1.minutes)
        assertEquals(2, sync.observeChangesToUpload().first().size)

        sync.markPlaceUploaded("home", t0, locationFetchedAt = t0)
        sync.markReminderUploaded("gift", t0)
        assertEquals(emptyList(), sync.observeChangesToUpload().first())
        assertFalse(sync.hasChangesToUpload())
    }

    @Test
    fun everyChangeOfAWaitingRowIsANewOne() = test {
        dao.insertPlace(home)
        dao.save(birthday)
        val before = sync.observeChangesToUpload().first().toSet()

        dao.setLocation("home", 48.2, 14.9, "Hauptplatz 1", later)
        dao.setCompleted("gift", later, later)

        val after = sync.observeChangesToUpload().first().toSet()
        assertEquals(2, after.size)
        assertEquals(emptySet(), before intersect after)
    }

    @Test
    fun movingOnOnlyChangesTheTimesAndIsNotUploaded() = test {
        dao.insertPlace(home)
        dao.save(birthday.copy(needsSync = false, startedAt = t0))
        val moved = repository.find("gift")!!.let { it.copy(title = "From before a download", notBefore = later, deadline = later + 1.hours, alerts = it.alerts.copy(startedAt = null)) }

        repository.moveOn(moved)

        assertEquals(birthday.copy(needsSync = false, notBefore = later, deadline = later + 1.hours), dao.find("gift"))
    }

    @Test
    fun onlyPlacesThatStillMatterAreLookedUpAgain() = test {
        fun store(id: String, isSaved: Boolean) = Place(id, id, GeoPoint(48.1, 14.9), googlePlaceId = id, isSaved = isSaved, locationFetchedAt = t0)
        repository.addPlace(store("saved", isSaved = true))
        repository.save(Reminder("open", "Open", place = store("open", isSaved = false)))
        repository.save(Reminder("done", "Done", place = store("done", isSaved = false), completedAt = t0))

        assertEquals(setOf("saved", "open"), repository.placesToRefresh(t0 + 26.days).map { it.id }.toSet())
        assertNotNull(repository.find("done")?.place, "Done reminders keep their place")
    }

    @Test
    fun theLastTripDecidesHowToTravel() = test {
        dao.insertPlace(home)
        val trip = birthday.copy(arriveBy = later, travelBufferMin = 5)
        dao.save(trip.copy(id = "new", travelMode = "walk", updatedAt = later))
        dao.save(trip.copy(id = "old", travelMode = "drive"))
        assertEquals("walk", dao.lastTravelMode())
    }
}
