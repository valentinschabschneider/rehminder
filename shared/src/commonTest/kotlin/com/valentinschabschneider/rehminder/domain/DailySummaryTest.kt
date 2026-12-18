package com.valentinschabschneider.rehminder.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

class DailySummaryTest {
    private val now = Instant.parse("2026-12-18T07:00:00Z")
    private val shop = Place("billa", "BILLA", GeoPoint(48.12, 14.87))

    @Test
    fun staysQuietWithoutOpenReminders() {
        val done = Reminder("a", "Done already", completedAt = now - 1.hours)
        assertNull(listOf(done).dailySummary(now))
        assertNull(emptyList<Reminder>().dailySummary(now))
    }

    @Test
    fun listsCurrentAndAnytime() {
        val current = Reminder("a", "Call mum", notBefore = now - 1.hours)
        val anytime = Reminder("b", "Fix bike")
        val summary = listOf(current, anytime).dailySummary(now)!!
        assertEquals(listOf("a", "b"), summary.doable.map { it.id })
        assertEquals(emptyList(), summary.atPlace)
    }

    @Test
    fun leavesOutLaterAndSnoozed() {
        val later = Reminder("a", "Later", notBefore = now + 2.hours)
        val snoozed = Reminder("b", "Snoozed", alerts = AlertState(snoozedUntil = now + 1.hours))
        val laterAtPlace = Reminder("c", "Shop later", notBefore = now + 2.hours, place = shop)
        assertNull(listOf(later, snoozed, laterAtPlace).dailySummary(now))
    }

    @Test
    fun countsPlacesSeparately() {
        val milk = Reminder("a", "Buy milk", place = shop)
        val summary = listOf(milk).dailySummary(now)!!
        assertEquals(emptyList(), summary.doable)
        assertEquals(listOf("a"), summary.atPlace.map { it.id })
    }

    @Test
    fun nextTimeIsTodayOrTomorrow() {
        val zone = TimeZone.of("Europe/Vienna")
        // 07:00 UTC is 08:00 in Vienna.
        assertEquals(Instant.parse("2026-12-18T08:00:00Z"), nextDailySummary(LocalTime(9, 0), now, zone))
        assertEquals(Instant.parse("2026-12-19T07:00:00Z"), nextDailySummary(LocalTime(8, 0), now, zone))
        assertEquals(Instant.parse("2026-12-19T06:30:00Z"), nextDailySummary(LocalTime(7, 30), now, zone))
    }
}
