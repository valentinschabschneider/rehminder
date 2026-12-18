package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import com.valentinschabschneider.rehminder.domain.PlaceTrigger.Arrive
import com.valentinschabschneider.rehminder.domain.PlaceTrigger.Leave
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class ReminderEngineTest {
    private val sixPm = Instant.parse("2026-12-17T18:00:00Z")
    private val sevenPm = sixPm + 1.hours
    private val elevenPm = sixPm + 5.hours

    private val clock = FakeClock(sixPm)
    private val phone = FakePhone()
    private val repository = ReminderRepository(FakeDao(), clock)
    private val engine = ReminderEngine(repository, phone, clock)
    private val home = Place("home", "Home", GeoPoint(48.1, 14.9))

    private fun bag(
        notBefore: Instant? = null,
        place: Place? = null,
        trigger: PlaceTrigger = Arrive,
        deadline: Instant? = null,
        action: DeadlineAction = DeadlineAction.Ring,
    ) = Reminder("bag", "Pack swim bag", "", notBefore, place, trigger, deadline, action)

    private suspend fun at(time: Instant) {
        clock.time = time
        engine.refresh()
    }

    private suspend fun agenda() = listOfNotNull(repository.find("bag")).toAgenda(clock.time)

    @Test
    fun remindsAtHomeAndRingsWhenStillNotDone() = runTest {
        repository.addPlace(home)
        engine.save(bag(notBefore = sevenPm, place = home, deadline = elevenPm))
        assertEquals(emptyList(), phone.watched, "Home doesn't matter before 7 pm")
        assertEquals(sevenPm, phone.wakeUp)

        at(sevenPm)
        assertEquals(listOf("bag"), phone.watched)
        assertEquals(emptyList(), phone.shown)
        assertEquals(elevenPm, phone.wakeUp)
        assertTrue(phone.wakeUpRings)

        clock.time = sevenPm + 30.minutes
        engine.onPlaceReached(listOf("bag"), Arrive)
        assertEquals(listOf(Alert.Start), phone.shown)
        assertEquals(1, agenda().current.size)
        assertEquals(emptyList(), phone.watched)

        at(elevenPm)
        assertEquals(listOf(Alert.Start, Alert.Ring), phone.shown)
        assertNull(phone.wakeUp)
    }

    @Test
    fun ringsEvenWhenThePlaceWasNeverReached() = runTest {
        repository.addPlace(home)
        engine.save(bag(place = home, deadline = elevenPm))
        at(elevenPm)
        assertEquals(listOf(Alert.Ring), phone.shown)
        assertEquals(1, agenda().current.size)
    }

    @Test
    fun staysQuietWhenDone() = runTest {
        engine.save(bag(notBefore = sevenPm, deadline = elevenPm))
        engine.setDone("bag", true)
        assertNull(phone.wakeUp)
        at(elevenPm)
        assertEquals(emptyList(), phone.shown)
    }

    @Test
    fun catchesUpAfterThePhoneWasOff() = runTest {
        engine.save(bag(notBefore = sevenPm, deadline = elevenPm))
        at(elevenPm + 8.hours)
        assertEquals(listOf(Alert.Ring), phone.shown)
    }

    @Test
    fun alertsOnlyOnce() = runTest {
        engine.save(bag(notBefore = sevenPm))
        repeat(3) { at(sevenPm) }
        assertEquals(listOf(Alert.Start), phone.shown)
    }

    @Test
    fun notifiesAtTheDeadlineWhenChosen() = runTest {
        engine.save(bag(deadline = elevenPm, action = DeadlineAction.Notify))
        assertTrue(!phone.wakeUpRings)
        at(elevenPm)
        assertEquals(listOf(Alert.Deadline), phone.shown)
    }

    @Test
    fun laterRemindsAgain() = runTest {
        engine.save(bag(notBefore = sevenPm))
        at(sevenPm)
        engine.snooze("bag", 1.hours)
        assertEquals(sevenPm + 1.hours, phone.wakeUp)
        assertEquals(1, agenda().upcoming.size)
        at(sevenPm + 1.hours)
        assertEquals(listOf(Alert.Start, Alert.Start), phone.shown)
        assertEquals(1, agenda().current.size)
    }

    @Test
    fun ringsAgainAfterSnoozing() = runTest {
        engine.save(bag(deadline = elevenPm))
        at(elevenPm)
        engine.snooze("bag", 10.minutes)
        assertTrue(phone.wakeUpRings)
        at(elevenPm + 10.minutes)
        assertEquals(listOf(Alert.Ring, Alert.Ring), phone.shown)
    }

    @Test
    fun snoozingNeverSkipsTheDeadline() = runTest {
        engine.save(bag(notBefore = sevenPm, deadline = sevenPm + 30.minutes))
        at(sevenPm)
        engine.snooze("bag", 1.hours)
        assertEquals(sevenPm + 30.minutes, phone.wakeUp)
    }

    @Test
    fun leavingIsNotArriving() = runTest {
        repository.addPlace(home)
        engine.save(bag(place = home, trigger = Leave))
        engine.onPlaceReached(listOf("bag"), Arrive)
        assertEquals(emptyList(), phone.shown)
        engine.onPlaceReached(listOf("bag"), Leave)
        assertEquals(listOf(Alert.Start), phone.shown)
    }

    @Test
    fun savingSomethingThatStartsNowDoesNotNotify() = runTest {
        engine.save(bag(notBefore = sixPm))
        assertEquals(emptyList(), phone.shown)
        assertEquals(1, agenda().current.size)
    }

    @Test
    fun canBeDoneRightAwayWithOnlyADeadline() = runTest {
        engine.save(bag(deadline = elevenPm + 48.hours))
        assertEquals(1, agenda().current.size)
        assertEquals(emptyList(), phone.shown)
        engine.snooze("bag", 1.hours)
        assertEquals(1, agenda().upcoming.size)
    }

    @Test
    fun aDeadlineAloneDoesNotSkipTheStartOrThePlace() = runTest {
        repository.addPlace(home)
        engine.save(bag(notBefore = sevenPm, deadline = elevenPm))
        assertEquals(1, agenda().upcoming.size)
        engine.save(bag(place = home, deadline = elevenPm))
        assertEquals(1, agenda().waitingForPlace.size)
    }

    @Test
    fun renamingKeepsWhatAlreadyHappened() = runTest {
        engine.save(bag(deadline = elevenPm))
        at(elevenPm)
        engine.save(repository.find("bag")!!.copy(title = "Pack towel"))
        assertEquals(listOf(Alert.Ring), phone.shown)
    }

    @Test
    fun movingTheDeadlineRingsAgain() = runTest {
        engine.save(bag(deadline = elevenPm))
        at(elevenPm)
        engine.save(repository.find("bag")!!.copy(deadline = elevenPm + 1.hours))
        at(elevenPm + 1.hours)
        assertEquals(listOf(Alert.Ring, Alert.Ring), phone.shown)
    }

    @Test
    fun takingBackDoneAfterTheDeadlineDoesNotRing() = runTest {
        engine.save(bag(deadline = elevenPm))
        engine.setDone("bag", true)
        clock.time = elevenPm + 1.hours
        engine.setDone("bag", false)
        assertEquals(emptyList(), phone.shown)
        assertEquals(1, agenda().current.size)
    }

    @Test
    fun deletedRemindersAreGone() = runTest {
        engine.save(bag(deadline = elevenPm))
        engine.delete("bag")
        assertNull(phone.wakeUp)
        assertNull(repository.find("bag"))
    }
}
