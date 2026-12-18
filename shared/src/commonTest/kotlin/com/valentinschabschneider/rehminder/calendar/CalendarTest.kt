package com.valentinschabschneider.rehminder.calendar

import com.valentinschabschneider.rehminder.data.ReminderRepository
import com.valentinschabschneider.rehminder.domain.FakeClock
import com.valentinschabschneider.rehminder.domain.FakeDao
import com.valentinschabschneider.rehminder.domain.FakePhone
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.ReminderEngine
import com.valentinschabschneider.rehminder.domain.TravelMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone

class CalendarTest {
    private val vienna = TimeZone.of("Europe/Vienna")
    private val now = Instant.parse("2026-12-18T10:00:00Z")
    private val dentistAt = Instant.parse("2026-12-21T08:00:00Z")

    private fun event(location: String? = "Dentist, Amstetten", begin: Instant = dentistAt, allDay: Boolean = false) =
        CalendarEvent(EventLink(7, dentistAt), "1", "Dentist", location, begin, allDay)

    @Test
    fun anEventWithALocationBecomesATripToItsStart() {
        val reminder = Reminder("r", "").filledFrom(event(), TravelMode.Drive, vienna)
        assertEquals("Dentist", reminder.title)
        assertEquals(dentistAt, reminder.trip?.arriveBy)
        assertEquals(TravelMode.Drive, reminder.trip?.mode)
        assertNull(reminder.deadline)
        assertEquals(LinkedEvent(EventLink(7, dentistAt), dentistAt), reminder.linkedEvent)
    }

    @Test
    fun anEventWithoutALocationBecomesADeadline() {
        val reminder = Reminder("r", "").filledFrom(event(location = null), TravelMode.Drive, vienna)
        assertNull(reminder.trip)
        assertEquals(dentistAt, reminder.deadline)
    }

    @Test
    fun anAllDayEventIsDueInTheMorning() {
        val midnight = Instant.parse("2026-12-20T23:00:00Z") // 21 Dec, local midnight in Vienna
        assertEquals(Instant.parse("2026-12-21T08:00:00Z"), event(begin = midnight, allDay = true).dueAt(vienna))
    }

    @Test
    fun aMovedEventMovesTheReminderAndAChangedTimeKeepsItsDistance() = runTest {
        val setup = Setup(event(location = null))
        // The user moved the deadline one hour before the appointment.
        setup.save(Reminder("r", "").filledFrom(event(location = null), TravelMode.Walk, vienna).let {
            it.copy(deadline = it.deadline!! - 1.hours)
        })
        setup.calendar.lookup = EventLookup.Found(event(location = null, begin = dentistAt + 2.hours))
        setup.follower.follow(vienna)
        val moved = setup.repository.find("r")!!
        assertEquals(dentistAt + 1.hours, moved.deadline)
        assertEquals(dentistAt + 2.hours, moved.linkedEvent?.seenBegin)
    }

    @Test
    fun aDeletedEventRemovesTheReminderAndSaysSo() = runTest {
        val setup = Setup(event())
        setup.save(Reminder("r", "").filledFrom(event(location = null), TravelMode.Walk, vienna))
        setup.calendar.lookup = EventLookup.Gone
        setup.follower.follow(vienna)
        assertNull(setup.repository.find("r"))
        assertEquals(listOf("r"), setup.removed)
    }

    @Test
    fun nothingChangesWhenTheCalendarCannotBeRead() = runTest {
        val setup = Setup(event())
        setup.save(Reminder("r", "").filledFrom(event(location = null), TravelMode.Walk, vienna))
        setup.calendar.lookup = EventLookup.Unknown
        setup.follower.follow(vienna)
        assertEquals(dentistAt, setup.repository.find("r")?.deadline)
    }

    private inner class Setup(event: CalendarEvent) {
        val calendar = FakeCalendars(EventLookup.Found(event))
        val repository = ReminderRepository(FakeDao(), FakeClock(now))
        val engine = ReminderEngine(repository, FakePhone(), FakeClock(now))
        val removed = mutableListOf<String>()
        val follower = EventFollower(repository, calendar, engine) { removed += it.id }

        suspend fun save(reminder: Reminder) = engine.save(reminder)
    }
}

private class FakeCalendars(var lookup: EventLookup) : Calendars {
    override val isAllowed = true
    override suspend fun calendars() = emptyList<CalendarInfo>()
    override suspend fun upcoming(from: Instant, until: Instant, hidden: Set<String>) = emptyList<CalendarEvent>()
    override suspend fun find(link: EventLink) = lookup
}
