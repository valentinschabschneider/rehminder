package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

class RepeatTest {
    private val vienna = TimeZone.of("Europe/Vienna")
    private fun local(text: String) = LocalDateTime.parse(text).toInstant(vienna)
    private fun kotlin.time.Instant?.text() = this?.toLocalDateTime(vienna)?.toString()?.replace('T', ' ')

    private val clock = FakeClock(local("2027-01-11T10:00"))
    private val phone = FakePhone()
    private val dao = FakeDao()
    private val repository = ReminderRepository(dao, clock)
    private var zone = vienna
    private val engine = ReminderEngine(repository, phone, clock, zone = { zone })

    /** "Put the bins out", every Tuesday, ringing at 9 pm if not done. */
    private val bins = Reminder(
        "bins",
        "Put the bins out",
        deadline = local("2027-01-12T21:00"),
        nag = Nag.Off,
        repeat = Repeat(Frequency.Weekly),
    )

    private suspend fun at(time: String) {
        clock.time = local(time)
        engine.refresh()
    }

    @Test
    fun doneMovesOnToTheNextTime() = runTest {
        engine.save(bins)
        engine.setDone("bins", true)
        val next = repository.find("bins")!!
        assertEquals("2027-01-19 21:00", next.deadline.text())
        assertNull(next.completedAt, "It stays open")
    }

    @Test
    fun withOnlyADeadlineItIsCurrentFromItsDayOn() {
        assertFalse(bins.isCurrent(local("2027-01-11T23:59"), vienna))
        assertTrue(bins.isCurrent(local("2027-01-12T00:00"), vienna))
    }

    @Test
    fun aMissedTimeStillRingsThenMovesOnWhenTheNextDayBegins() = runTest {
        engine.save(bins)
        at("2027-01-12T21:00")
        assertEquals(listOf(Alert.Ring), phone.shown)
        at("2027-01-15T12:00")
        assertEquals("2027-01-12 21:00", repository.find("bins")!!.deadline.text(), "Still overdue this week")
        at("2027-01-19T00:00")
        assertEquals("2027-01-19 21:00", repository.find("bins")!!.deadline.text())
        at("2027-01-19T21:00")
        assertEquals(listOf(Alert.Ring, Alert.Ring), phone.shown)
    }

    @Test
    fun missedTimesDontPileUp() = runTest {
        engine.save(bins)
        at("2027-02-10T12:00")
        // Last Tuesday is the one still to do, not the four before it.
        assertEquals("2027-02-09 21:00", repository.find("bins")!!.deadline.text())
    }

    @Test
    fun aDailyStartTimeComesBackEveryEvening() = runTest {
        engine.save(Reminder("vitamins", "Take vitamins", notBefore = local("2027-01-11T18:00"), repeat = Repeat(Frequency.Daily)))
        at("2027-01-11T18:00")
        assertEquals(listOf(Alert.Start), phone.shown)
        engine.setDone("vitamins", true)
        assertEquals("2027-01-12 18:00", repository.find("vitamins")!!.notBefore.text())
        at("2027-01-12T18:00")
        assertEquals(listOf(Alert.Start, Alert.Start), phone.shown)
    }

    @Test
    fun keepsTheClockTimeAcrossSummerTime() {
        val daily = Reminder("r", "R", deadline = local("2027-03-27T09:00"), repeat = Repeat(Frequency.Daily))
        val next = daily.nextTime(daily.deadline!!, vienna)!!
        assertEquals("2027-03-28 09:00", next.deadline.text())
        assertEquals(23.hours, next.deadline!! - daily.deadline!!)
    }

    @Test
    fun chosenWeekdays() {
        val days = Repeat(Frequency.Weekly, setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))
        val gym = Reminder("gym", "Gym", notBefore = local("2027-01-11T18:00"), repeat = days)
        val thursday = gym.nextTime(gym.notBefore!!, vienna)!!
        assertEquals("2027-01-14 18:00", thursday.notBefore.text())
        assertEquals("2027-01-18 18:00", thursday.nextTime(thursday.notBefore!!, vienna)!!.notBefore.text())
    }

    @Test
    fun yearlyMovesEveryTimeByAYear() {
        val present = Reminder(
            "anna",
            "Buy a present for Anna",
            notBefore = local("2027-02-17T09:00"),
            deadline = local("2027-03-02T20:00"),
            repeat = Repeat(Frequency.Yearly),
        )
        val next = present.nextTime(present.deadline!!, vienna)!!
        assertEquals("2028-02-17 09:00", next.notBefore.text())
        assertEquals("2028-03-02 20:00", next.deadline.text())
    }

    @Test
    fun storedNamesRoundTrip() {
        listOf(
            Repeat(Frequency.Daily),
            Repeat(Frequency.Weekly),
            Repeat(Frequency.Weekly, setOf(DayOfWeek.FRIDAY, DayOfWeek.TUESDAY)),
            Repeat(Frequency.Monthly),
            Repeat(Frequency.Yearly),
            Repeat(Frequency.Monthly, dayOfMonth = 31),
            Repeat(Frequency.Yearly, dayOfMonth = 29),
        ).forEach { assertEquals(it, Repeat.parse(it.storedName)) }
        assertEquals("weekly:TUESDAY,FRIDAY", Repeat(Frequency.Weekly, setOf(DayOfWeek.FRIDAY, DayOfWeek.TUESDAY)).storedName)
        assertEquals("monthly:31", Repeat(Frequency.Monthly, dayOfMonth = 31).storedName)
        listOf("monthly:28", "monthly:32", "monthly:x", "monthly:").forEach {
            assertEquals(Repeat(Frequency.Monthly), Repeat.parse(it), it)
        }
        assertNull(Repeat.parse(null))
    }

    private fun Reminder.times(count: Int) =
        generateSequence(this) { it.nextTime(it.repeatAnchor!!, vienna) }.drop(1).take(count).toList()

    @Test
    fun theEndOfTheMonthComesBackAfterAShortMonth() {
        val rent = Reminder("rent", "Pay the rent", deadline = local("2027-01-31T20:00"), repeat = Repeat(Frequency.Monthly))
        assertEquals(
            listOf("2027-02-28 20:00", "2027-03-31 20:00", "2027-04-30 20:00", "2027-05-31 20:00"),
            rent.times(4).map { it.deadline.text() },
        )
    }

    @Test
    fun aLeapDayComesBack() {
        val leap = Reminder(
            "leap",
            "Leap day",
            notBefore = local("2028-02-29T09:00"),
            deadline = local("2028-02-29T20:00"),
            repeat = Repeat(Frequency.Yearly),
        )
        val times = leap.times(4)
        assertEquals(
            listOf("2029-02-28 20:00", "2030-02-28 20:00", "2031-02-28 20:00", "2032-02-29 20:00"),
            times.map { it.deadline.text() },
        )
        assertEquals("2032-02-29 09:00", times.last().notBefore.text())
    }

    @Test
    fun aShortMonthKeepsTheStartBeforeTheDeadline() {
        val monthly = Reminder(
            "r",
            "R",
            notBefore = local("2027-01-30T23:00"),
            deadline = local("2027-01-31T22:00"),
            repeat = Repeat(Frequency.Monthly),
        )
        assertEquals(
            listOf("2027-02-27 23:00", "2027-03-30 23:00"),
            monthly.times(2).map { it.notBefore.text() },
        )
        val yearly = monthly.copy(
            notBefore = local("2028-02-28T23:00"),
            deadline = local("2028-02-29T22:00"),
            repeat = Repeat(Frequency.Yearly),
        ).times(1).single()
        assertEquals("2029-02-27 23:00", yearly.notBefore.text())
        assertEquals("2029-02-28 22:00", yearly.deadline.text())
    }

    @Test
    fun savingRemembersTheDayUntilAnotherDateIsPicked() = runTest {
        suspend fun stored() = repository.find("rent")!!
        engine.save(Reminder("rent", "Pay", deadline = local("2027-01-31T20:00"), repeat = Repeat(Frequency.Monthly)))
        assertEquals("monthly:31", stored().repeat?.storedName)
        engine.setDone("rent", true)
        assertEquals("2027-02-28 20:00", stored().deadline.text())
        // The form offers "monthly" without a day, and another clock time is no other date.
        engine.save(stored().copy(deadline = local("2027-02-28T18:00"), repeat = Repeat(Frequency.Monthly)))
        assertEquals("monthly:31", stored().repeat?.storedName)
        engine.save(stored().copy(deadline = local("2027-02-27T18:00")))
        assertEquals("monthly", stored().repeat?.storedName)
        engine.save(stored().copy(deadline = local("2027-02-28T18:00")))
        assertEquals("monthly", stored().repeat?.storedName, "Now the 28th was picked")
    }

    @Test
    fun movingOnIsNoEditButDoneIs() = runTest {
        engine.save(bins)
        val saved = dao.find("bins")!!
        dao.save(saved.copy(needsSync = false))
        at("2027-02-10T12:00")
        val moved = dao.find("bins")!!
        assertEquals("2027-02-09 21:00", moved.deadline.text())
        assertEquals(saved.updatedAt, moved.updatedAt)
        assertEquals(false, moved.needsSync)
        engine.setDone("bins", true)
        assertEquals(clock.time, dao.find("bins")!!.updatedAt)
        assertTrue(dao.find("bins")!!.needsSync)
    }

    private val newYork = TimeZone.of("America/New_York")
    private fun inNewYork(text: String) = LocalDateTime.parse(text).toInstant(newYork)

    @Test
    fun sevenStaysSevenInAnotherTimeZone() = runTest {
        engine.save(Reminder("pills", "Pills", deadline = local("2027-01-12T07:00"), nag = Nag.Off, repeat = Repeat(Frequency.Daily)))
        assertEquals("Europe/Vienna", repository.find("pills")!!.timeZone)
        zone = newYork
        engine.refresh()
        val there = repository.find("pills")!!
        assertEquals(inNewYork("2027-01-12T07:00"), there.deadline)
        assertEquals("America/New_York", there.timeZone)
        assertEquals(there.deadline, phone.wakeUp)
    }

    @Test
    fun doneInAnotherTimeZoneMovesOnToItsClockTime() = runTest {
        engine.save(Reminder("pills", "Pills", deadline = local("2027-01-12T07:00"), repeat = Repeat(Frequency.Daily)))
        zone = newYork
        engine.setDone("pills", true)
        val next = repository.find("pills")!!
        assertEquals(inNewYork("2027-01-13T07:00"), next.deadline)
        assertEquals("America/New_York", next.timeZone)
    }

    @Test
    fun anotherTimeZoneKeepsWhatWasAlreadyAlerted() {
        val marks = AlertState(startedAt = clock.time, shownAt = clock.time, leaveAt = clock.time, tripCheckedAt = clock.time)
        val here = bins.copy(timeZone = "Europe/Vienna", alerts = marks)
        val there = here.catchUp(clock.time, newYork)!!
        assertEquals(marks.copy(leaveAt = null, tripCheckedAt = null), there.alerts)
        assertNull(here.catchUp(clock.time, vienna))
    }

    @Test
    fun onlyKnownZonesOfRepeatingRemindersShift() = runTest {
        assertNull(bins.catchUp(clock.time, newYork))
        assertNull(bins.copy(timeZone = "Mars/Olympus").catchUp(clock.time, newYork))
        engine.save(bins.copy(repeat = null, timeZone = "Europe/Vienna"))
        assertNull(repository.find("bins")!!.timeZone)
        zone = newYork
        engine.refresh()
        assertEquals(bins.deadline, repository.find("bins")!!.deadline)
    }
}
