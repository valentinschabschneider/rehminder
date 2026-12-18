package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

class NaggingTest {
    private val vienna = TimeZone.of("Europe/Vienna")
    private fun local(text: String) = LocalDateTime.parse(text).toInstant(vienna)

    private val monday9 = local("2027-01-11T09:00")
    private val friday17 = local("2027-01-15T17:00")

    private val clock = FakeClock(monday9 - 1.hours)
    private val phone = RecordingPhone(clock)
    private val repository = ReminderRepository(FakeDao(), clock)
    private val engine = ReminderEngine(repository, phone, clock, zone = { vienna })

    private fun taxOffice(nag: Nag, notBefore: Instant = monday9, deadline: Instant = friday17) =
        Reminder("tax", "Call the tax office", notBefore = notBefore, deadline = deadline, nag = nag)

    /** Lets the time run from wake-up to wake-up, until there's nothing more to wait for. */
    private suspend fun runUntilQuiet(limit: Int = 30) {
        repeat(limit) {
            val next = phone.wakeUp ?: return
            clock.time = next
            engine.refresh()
        }
    }

    private fun shown() = phone.log.map { (time, alert) ->
        "${time.toLocalDateTime(vienna).toString().replace('T', ' ')} $alert"
    }

    @Test
    fun gentlyComesBackMoreOftenAsTheDeadlineGetsCloser() = runTest {
        engine.save(taxOffice(Nag.Gently))
        runUntilQuiet()
        assertEquals(
            listOf(
                "2027-01-11 09:00 Start",
                "2027-01-13 13:00 Nudge",
                "2027-01-14 15:00 Nudge",
                // 4 am is at night, so it waits for the morning.
                "2027-01-15 08:00 Nudge",
                "2027-01-15 12:30 Nudge",
                "2027-01-15 16:00 Warning",
                "2027-01-15 17:00 Ring",
            ),
            shown(),
        )
    }

    @Test
    fun hardNudgesAtMostHourly() = runTest {
        engine.save(taxOffice(Nag.Hard, notBefore = local("2027-01-15T09:00")))
        runUntilQuiet()
        assertEquals(
            listOf(
                "2027-01-15 09:00 Start",
                "2027-01-15 13:00 Nudge",
                "2027-01-15 15:00 Nudge",
                "2027-01-15 16:00 Warning",
                "2027-01-15 17:00 Ring",
            ),
            shown(),
        )
    }

    @Test
    fun offOnlyStartsAndRings() = runTest {
        engine.save(taxOffice(Nag.Off))
        runUntilQuiet()
        assertEquals(listOf("2027-01-11 09:00 Start", "2027-01-15 17:00 Ring"), shown())
    }

    @Test
    fun laterNeverGoesPastTheDeadline() = runTest {
        engine.save(taxOffice(Nag.Off, notBefore = local("2027-01-15T16:30")))
        clock.time = local("2027-01-15T16:30")
        engine.refresh()
        engine.snooze("tax", SNOOZE_LATER)
        assertEquals(friday17, repository.find("tax")?.alerts?.snoozedUntil)
        runUntilQuiet()
        assertEquals(listOf("2027-01-15 16:30 Start", "2027-01-15 17:00 Ring"), shown())
    }

    @Test
    fun aDeadlineThatIsAlreadyCloseDoesNotWarnRightAway() = runTest {
        clock.time = local("2027-01-15T16:30")
        engine.save(Reminder("tax", "Call the tax office", deadline = friday17))
        runUntilQuiet()
        assertEquals(listOf("2027-01-15 17:00 Ring"), shown())
    }

    @Test
    fun doneStopsEverything() = runTest {
        engine.save(taxOffice(Nag.Hard))
        clock.time = monday9
        engine.refresh()
        engine.setDone("tax", true)
        runUntilQuiet()
        assertEquals(listOf("2027-01-11 09:00 Start"), shown())
    }

    @Test
    fun aPlaceThatIsNeverReachedStillWarns() = runTest {
        val shop = Place("shop", "Shop", GeoPoint(48.2, 16.4))
        repository.addPlace(shop)
        engine.save(taxOffice(Nag.Gently).copy(place = shop))
        runUntilQuiet()
        assertEquals(listOf("2027-01-15 16:00 Warning", "2027-01-15 17:00 Ring"), shown())
    }
}

private class RecordingPhone(private val clock: FakeClock) : AlertPlatform {
    val log = mutableListOf<Pair<Instant, Alert>>()
    var wakeUp: Instant? = null

    override suspend fun show(reminder: Reminder, alert: Alert) {
        log += clock.time to alert
    }

    override fun hide(reminderId: String) = Unit

    override fun wakeUpAt(time: Instant?, rings: Boolean) {
        wakeUp = time
    }

    override suspend fun watchPlaces(reminders: List<Reminder>) = Unit
}
