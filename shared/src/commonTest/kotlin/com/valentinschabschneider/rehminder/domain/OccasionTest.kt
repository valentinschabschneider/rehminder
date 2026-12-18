package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.toDomain
import com.valentinschabschneider.rehminder.data.toEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class OccasionTest {
    private val vienna = TimeZone.of("Europe/Vienna")
    private fun kotlin.time.Instant?.text() = this?.toLocalDateTime(vienna)?.toString()?.replace('T', ' ')

    private val annasBirthday = Occasion("Anna's birthday", LocalDate(2027, 3, 3))
    private val present = Reminder("anna", "buy a present for Anna")
        .preparingFor(annasBirthday, LeadTime.TwoWeeks, DueBefore.DayBefore, yearly = true, zone = vienna)

    @Test
    fun startsTwoWeeksBeforeAndIsDueTheDayBefore() {
        assertEquals("2027-02-17 09:00", present.notBefore.text())
        assertEquals("2027-03-02 18:00", present.deadline.text())
        assertEquals(Repeat(Frequency.Yearly), present.repeat)
        assertEquals(14, annasBirthday.daysBefore(present.notBefore!!, vienna))
        assertEquals(1, annasBirthday.daysBefore(present.deadline!!, vienna))
    }

    @Test
    fun nextYearMovesTheDateToo() {
        val next = present.nextTime(present.deadline!!, vienna)!!
        assertEquals(LocalDate(2028, 3, 3), next.occasion?.date)
        assertEquals("2028-02-17 09:00", next.notBefore.text())
        assertEquals("2028-03-02 18:00", next.deadline.text())
    }

    @Test
    fun theNextBirthdayIsThisYearOrNext() {
        val today = LocalDate(2026, 12, 18)
        assertEquals(LocalDate(2027, 3, 3), nextDate(3, 3, today))
        assertEquals(LocalDate(2026, 12, 18), nextDate(12, 18, today))
        assertEquals(LocalDate(2027, 2, 28), nextDate(2, 29, today))
    }

    @Test
    fun isStoredAndReadBack() {
        assertEquals(present, present.toEntity(createdAt = 1, updatedAt = 1).toDomain(null))
    }
}
