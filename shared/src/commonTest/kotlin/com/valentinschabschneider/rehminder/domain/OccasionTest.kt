package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.toDomain
import com.valentinschabschneider.rehminder.data.toEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

class OccasionTest {
    private val vienna = TimeZone.of("Europe/Vienna")
    private fun kotlin.time.Instant?.text() = this?.toLocalDateTime(vienna)?.toString()?.replace('T', ' ')

    private val annasBirthday = Occasion("Anna's birthday", LocalDate(2027, 3, 3))
    private val present = Reminder(
        "anna",
        "buy a present for Anna",
        occasion = annasBirthday,
        notBefore = LocalDateTime(2027, 2, 17, 9, 0).toInstant(vienna),
        deadline = LocalDateTime(2027, 3, 2, 18, 0).toInstant(vienna),
        repeat = Repeat(Frequency.Yearly),
    )

    @Test
    fun nextYearMovesTheDateToo() {
        val next = present.nextTime(present.deadline!!, vienna)!!
        assertEquals(LocalDate(2028, 3, 3), next.occasion?.date)
        assertEquals("2028-02-17 09:00", next.notBefore.text())
        assertEquals("2028-03-02 18:00", next.deadline.text())
    }

    @Test
    fun isStoredAndReadBack() {
        assertEquals(present, present.toEntity(createdAt = kotlin.time.Instant.fromEpochMilliseconds(1), updatedAt = kotlin.time.Instant.fromEpochMilliseconds(1)).toDomain(null))
    }
}
