package com.valentinschabschneider.rehminder.parse

import com.valentinschabschneider.rehminder.domain.DeadlineAction
import com.valentinschabschneider.rehminder.domain.Frequency
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.Place
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.Repeat
import com.valentinschabschneider.rehminder.domain.TravelMode
import com.valentinschabschneider.rehminder.domain.Trip
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class UnderstoodTest {
    private val home = Place("home", "Zuhause", GeoPoint(48.2, 16.37))
    private val empty = Reminder("r1", title = "")

    @Test
    fun fillsEverythingUnderstood() {
        val parsed = ParsedReminder(
            title = "Schwimmtasche packen",
            notBefore = "2026-12-18T17:00:00.000Z",
            deadline = "2026-12-18T22:00:00.000Z",
            deadlineAction = "notify",
            place = ParsedPlace("saved", name = "zuhause"),
            placeTrigger = "leave",
        )
        val (reminder, request) = empty.understood(parsed, listOf(home))
        assertEquals("Schwimmtasche packen", reminder.title)
        assertEquals(Instant.parse("2026-12-18T17:00:00Z"), reminder.notBefore)
        assertEquals(Instant.parse("2026-12-18T22:00:00Z"), reminder.deadline)
        assertEquals(DeadlineAction.Notify, reminder.deadlineAction)
        assertEquals(home, reminder.place)
        assertEquals(PlaceTrigger.Leave, reminder.placeTrigger)
        assertNull(request)
    }

    @Test
    fun everyDayRepeats() {
        val parsed = ParsedReminder(title = "App testen", notBefore = "2026-12-19T06:00:00.000Z", repeat = "daily")
        val reminder = empty.understood(parsed, emptyList()).reminder
        assertEquals(Repeat(Frequency.Daily), reminder.repeat)
        assertEquals(reminder.repeat, reminder.understood(ParsedReminder(title = "x"), emptyList()).reminder.repeat)
    }

    @Test
    fun aStoreHasToBePicked() {
        val (reminder, request) = empty.understood(
            ParsedReminder(title = "Milch kaufen", place = ParsedPlace("search", query = " Billa ")),
            listOf(home),
        )
        assertNull(reminder.place)
        assertEquals(PlaceRequest(query = "Billa"), request)
    }

    @Test
    fun homeWithoutASavedPlaceIsSetUp() {
        val (reminder, request) = empty.understood(
            ParsedReminder(title = "Essen einräumen", place = ParsedPlace("new", name = "Zuhause"), placeTrigger = "arrive"),
            emptyList(),
        )
        assertNull(reminder.place)
        assertEquals(PlaceRequest(name = "Zuhause"), request)
    }

    @Test
    fun beingSomewhereByATimeIsATrip() {
        val withTimes = empty.copy(notBefore = Instant.parse("2026-12-18T08:00:00Z"), placeTrigger = PlaceTrigger.Leave)
        val (reminder, _) = withTimes.understood(
            ParsedReminder(
                title = "Zahnarzt",
                place = ParsedPlace("saved", name = "Zuhause"),
                arriveBy = "2026-12-19T14:00:00.000Z",
                travelMode = "bicycle",
            ),
            listOf(home),
        )
        assertEquals(Trip(Instant.parse("2026-12-19T14:00:00Z"), TravelMode.Bicycle), reminder.trip)
        assertNull(reminder.notBefore)
        assertNull(reminder.deadline)
        assertEquals(PlaceTrigger.Arrive, reminder.placeTrigger)

        val (unsaidMode, _) = empty.understood(ParsedReminder(arriveBy = "2026-12-19T14:00:00.000Z"), emptyList())
        assertEquals(TravelMode.Transit, unsaidMode.trip?.mode)

        val (notATrip, _) = reminder.understood(ParsedReminder(deadline = "2026-12-19T20:00:00.000Z"), emptyList())
        assertNull(notATrip.trip)
    }

    @Test
    fun keepsWhatWasNotUnderstood() {
        val typed = empty.copy(title = "Already typed", deadlineAction = DeadlineAction.Ring)
        val (reminder, _) = typed.understood(ParsedReminder(deadline = "not a time"), emptyList())
        assertEquals("Already typed", reminder.title)
        assertNull(reminder.deadline)
        assertEquals(DeadlineAction.Ring, reminder.deadlineAction)
    }
}
