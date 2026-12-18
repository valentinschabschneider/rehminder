package com.valentinschabschneider.rehminder.ui.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class TutorialExampleTest {
    private val zone = TimeZone.of("Europe/Vienna")
    private fun at(text: String) = LocalDateTime.parse(text).toInstant(zone)

    @Test
    fun ringsTonight() = assertEquals(at("2026-12-18T23:00"), tonightAt11(at("2026-12-18T09:30"), zone))

    @Test
    fun ringsTomorrowWhenTonightIsTooClose() =
        assertEquals(at("2026-12-19T23:00"), tonightAt11(at("2026-12-18T22:15"), zone))
}
