package com.valentinschabschneider.rehminder.domain

import kotlinx.datetime.LocalDate

/**
 * The day that an older reminder gets ready for, such as a birthday. It can no longer be set: a start, a deadline and
 * a repeat cover it. Stored ones keep their name in the list.
 */
data class Occasion(val name: String, val date: LocalDate)
