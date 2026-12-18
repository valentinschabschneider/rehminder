package com.valentinschabschneider.rehminder.data

import com.valentinschabschneider.rehminder.domain.AlertState
import com.valentinschabschneider.rehminder.domain.DeadlineAction
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.Place
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class ReminderMappingTest {
    private val now = Instant.parse("2026-12-17T17:00:00Z")
    private val home = Place("home", "Home", GeoPoint(48.1, 14.9), radiusM = 200)

    @Test
    fun everyFieldSurvivesTheDatabase() {
        for (trigger in PlaceTrigger.entries) for (action in DeadlineAction.entries) {
            val reminder = Reminder(
                id = "id",
                title = "Pack swim bag",
                notes = "Goggles",
                notBefore = Instant.parse("2026-12-17T18:00:00Z"),
                place = home,
                placeTrigger = trigger,
                deadline = Instant.parse("2026-12-17T22:00:00Z"),
                deadlineAction = action,
                completedAt = Instant.parse("2026-12-17T20:00:00Z"),
                alerts = AlertState(
                    startedAt = Instant.parse("2026-12-17T18:30:00Z"),
                    deadlineAlertedAt = Instant.parse("2026-12-17T22:00:00Z"),
                    snoozedUntil = Instant.parse("2026-12-17T22:10:00Z"),
                ),
            )
            assertEquals(reminder, reminder.toEntity(createdAt = now, updatedAt = now).toDomain(home))
        }
    }

    @Test
    fun placesSurviveTheDatabase() {
        assertEquals(home, home.toEntity(now = now).toDomain())
        val store = home.copy(
            googlePlaceId = "ChIJbilla",
            address = "Hauptplatz 1, 3300 Amstetten",
            isSaved = false,
            locationFetchedAt = Instant.parse("2026-12-17T18:00:00Z"),
        )
        assertEquals(store, store.toEntity(now = now).toDomain())
    }

    @Test
    fun newRemindersWaitForSync() = assertTrue(Reminder("id", "Title").toEntity(createdAt = now, updatedAt = now).needsSync)
}
