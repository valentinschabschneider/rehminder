package com.valentinschabschneider.rehminder.domain

import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** The home screen's sections. Every reminder is in exactly one of them, except those done long ago. */
data class Agenda(
    val current: List<Reminder> = emptyList(),
    val upcoming: List<Reminder> = emptyList(),
    val waitingForPlace: List<Reminder> = emptyList(),
    val anytime: List<Reminder> = emptyList(),
    val done: List<Reminder> = emptyList(),
) {
    val open get() = current + upcoming + waitingForPlace + anytime
}

private val DONE_STAYS_VISIBLE = 24.hours

fun List<Reminder>.toAgenda(now: Instant): Agenda {
    val (done, open) = partition { it.isDone }
    val (current, later) = open.partition { it.isCurrent(now) }
    val (forPlace, others) = later.partition { it.trip == null && it.place != null && it.alerts.startedAt == null && !it.isSnoozed(now) }
    val (upcoming, anytime) = others.partition { it.nextWakeUp(now) != null }
    return Agenda(
        current = current.sortedBy { it.dueAt ?: Instant.DISTANT_FUTURE },
        upcoming = upcoming.sortedBy { it.nextWakeUp(now) },
        waitingForPlace = forPlace,
        anytime = anytime,
        done = done.filter { now - it.completedAt!! < DONE_STAYS_VISIBLE }.sortedByDescending { it.completedAt },
    )
}
