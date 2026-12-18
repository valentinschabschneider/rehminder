package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
    private val repository = ReminderRepository(FakeDao(), clock)
    private val engine = ReminderEngine(repository, phone, clock, zone = { vienna })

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
        ).forEach { assertEquals(it, Repeat.parse(it.storedName)) }
        assertEquals("weekly:TUESDAY,FRIDAY", Repeat(Frequency.Weekly, setOf(DayOfWeek.FRIDAY, DayOfWeek.TUESDAY)).storedName)
        assertNull(Repeat.parse(null))
    }
}
