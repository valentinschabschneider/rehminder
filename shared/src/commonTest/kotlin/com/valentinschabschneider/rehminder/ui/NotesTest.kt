package com.valentinschabschneider.rehminder.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class NotesTest {
    private fun links(text: String) = findLinks(text).map { text.substring(it.range) to it.uri }

    @Test
    fun findsWebLinks() = assertEquals(
        listOf("https://example.com/a?b=1" to "https://example.com/a?b=1", "www.orf.at" to "https://www.orf.at"),
        links("See https://example.com/a?b=1. Or www.orf.at!"),
    )

    @Test
    fun findsMailAddresses() = assertEquals(
        listOf("anna.maier@example.at" to "mailto:anna.maier@example.at"),
        links("Write to anna.maier@example.at."),
    )

    @Test
    fun findsPhoneNumbers() = assertEquals(
        listOf("+43 664 123 4567" to "tel:+436641234567", "0664/1234567" to "tel:06641234567"),
        links("Call +43 664 123 4567 or 0664/1234567"),
    )

    @Test
    fun leavesTimesDatesAndAmountsAlone() =
        assertEquals(emptyList(), links("At 08:30 on 01.02.2026, bring 0,50 € and order 12345678"))

    @Test
    fun aMailAddressInALinkStaysPartOfTheLink() =
        assertEquals(listOf("https://x.com/@me" to "https://x.com/@me"), links("https://x.com/@me"))

    @Test
    fun plainTextHasNoLinks() = assertEquals(emptyList(), links("Bring the blue bag"))
}
