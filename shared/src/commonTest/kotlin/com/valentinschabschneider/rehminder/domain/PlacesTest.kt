package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.FoundPlace
import com.valentinschabschneider.rehminder.PlaceSearch
import com.valentinschabschneider.rehminder.PlaceSearchSession
import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class PlacesTest {
    private val today = Instant.parse("2026-12-17T18:00:00Z")

    private val clock = FakeClock(today)
    private val phone = FakePhone()
    private val repository = ReminderRepository(FakeDao(), clock)
    private val engine = ReminderEngine(repository, phone, clock)
    private val search = FakeSearch()
    private val refresher = PlaceRefresher(repository, search, engine, clock)

    private val billa = Place(
        id = "billa",
        name = "BILLA",
        location = GeoPoint(48.12, 14.87),
        googlePlaceId = "ChIJbilla",
        address = "Waidhofner Str. 1, 3300 Amstetten, Österreich",
        isSaved = false,
        locationFetchedAt = today,
    )
    private val home = Place("home", "Zuhause", GeoPoint(48.1, 14.9))

    private fun shopping(place: Place) = Reminder("shopping", "Buy milk", place = place)

    @Test
    fun onlyPlacesFromGoogleAreRefreshed() {
        assertFalse(home.needsRefresh(today + 100.days), "Where I was has no place ID and is never refreshed")
        assertFalse(billa.needsRefresh(today + 24.days))
        assertTrue(billa.needsRefresh(today + 25.days), "Well before Google's 30 days")
        assertTrue(billa.copy(locationFetchedAt = null).needsRefresh(today))
    }

    @Test
    fun refreshingMovesTheWatchedPlace() = runTest {
        engine.save(shopping(billa))
        assertTrue(refresher.refresh())
        assertEquals(0, search.refreshed, "Nothing to do yet")

        clock.time = today + 26.days
        search.found = FoundPlace("ChIJbilla", null, "Neue Str. 2, 3300 Amstetten", GeoPoint(48.13, 14.88))
        assertTrue(refresher.refresh())
        val place = repository.find("shopping")!!.place!!
        assertEquals(GeoPoint(48.13, 14.88), place.location)
        assertEquals("Neue Str. 2, 3300 Amstetten", place.address)
        assertEquals("BILLA", place.name, "The name stays as chosen")
        assertEquals(today + 26.days, place.locationFetchedAt)
        assertEquals(listOf("shopping"), phone.watched)
        assertFalse(place.needsRefresh(clock.time))
    }

    @Test
    fun aFailedRefreshIsTriedAgain() = runTest {
        engine.save(shopping(billa))
        clock.time = today + 26.days
        search.found = null
        assertFalse(refresher.refresh())
        assertTrue(repository.find("shopping")!!.place!!.needsRefresh(clock.time))
    }

    @Test
    fun aOneTimePlaceIsNotOfferedAgainAndGoesAwayWithItsReminder() = runTest {
        engine.save(shopping(billa))
        assertEquals(billa, repository.find("shopping")!!.place)
        assertEquals(emptyList(), repository.places.first())

        engine.delete("shopping")
        assertEquals(emptyList(), repository.placesToRefresh(today + 100.days), "The place is gone")
    }

    @Test
    fun aOneTimePlaceGoesAwayWhenTheReminderUsesAnotherPlace() = runTest {
        repository.addPlace(home)
        engine.save(shopping(billa))
        engine.save(shopping(home))
        assertEquals(emptyList(), repository.placesToRefresh(today + 100.days))
        assertEquals(listOf(home), repository.places.first())
    }

    @Test
    fun aSavedPlaceStaysAfterItsReminderIsDeleted() = runTest {
        val saved = billa.copy(name = "Supermarkt", isSaved = true)
        repository.addPlace(saved)
        engine.save(shopping(saved))
        engine.delete("shopping")
        assertEquals(listOf(saved), repository.places.first())
    }

    @Test
    fun storesOpenTheirOwnPageInGoogleMaps() = assertEquals(
        "https://www.google.com/maps/search/?api=1" +
            "&query=Waidhofner%20Str.%201%2C%203300%20Amstetten%2C%20%C3%96sterreich&query_place_id=ChIJbilla",
        billa.googleMapsUrl(),
    )

    @Test
    fun aSavedStoreOpensByItsAddressNotItsPersonalName() = assertEquals(
        billa.googleMapsUrl(),
        billa.copy(name = "Supermarkt", isSaved = true).googleMapsUrl(),
    )

    @Test
    fun placesWithoutAGooglePlaceIdOpenByCoordinates() = assertNull(home.googleMapsUrl())

    @Test
    fun theRoughLocationIsAboutOneKilometre() =
        assertEquals(GeoPoint(48.12, 14.87), GeoPoint(48.12345, 14.86789).roughly())
}

private class FakeSearch : PlaceSearch {
    var found: FoundPlace? = null
    var refreshed = 0

    override val isAvailable = true
    override fun newSession(): PlaceSearchSession = error("Not used")
    override suspend fun refresh(placeId: String): FoundPlace? {
        refreshed++
        return found
    }
}
