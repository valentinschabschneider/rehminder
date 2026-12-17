package com.valentinschabschneider.rehminder.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReminderTest {
    @Test
    fun trimsTitle() = assertEquals("Pack swim bag", normalizeTitle("  Pack swim bag \n"))

    @Test
    fun rejectsBlankTitle() = assertNull(normalizeTitle(" \n "))

    @Test
    fun limitsTitleLength() = assertEquals(MAX_TITLE_LENGTH, normalizeTitle("a".repeat(500))?.length)
}
