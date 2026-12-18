package com.valentinschabschneider.rehminder

import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.Place
import kotlin.time.Instant
import kotlinx.datetime.LocalTime

/** Small things every platform does in its own way. */
interface Device {
    /** Follows the phone's 12 or 24 hour setting. */
    fun formatTime(time: Instant): String

    /** A short date with the weekday, such as "Sat, Dec 19". */
    fun formatDate(time: Instant): String

    /** Such as "3 Mar", without the weekday and the time. */
    fun formatDay(time: Instant): String

    /** Opens the place in the phone's map app, which also offers navigation. */
    fun mapUri(place: Place): String

    /** Needs the location permission. Null when the position can't be determined. */
    suspend fun currentLocation(): GeoPoint?

    /** A quick position to within about 1 km. Null without the location permission, which this never asks for. */
    suspend fun roughLocation(): GeoPoint?
}

/** What the user has allowed, and how to ask for more. */
interface DevicePermissions {
    val notifications: Boolean
    val location: Boolean
    val backgroundLocation: Boolean

    /** True when the phone can watch places. That needs more than the permission. */
    val locationTurnedOn: Boolean
    val ringOverLockScreen: Boolean
    val calendar: Boolean

    fun requestNotifications()
    fun requestLocation(onResult: (Boolean) -> Unit = {})
    fun requestBackgroundLocation()
    fun turnOnLocation()
    fun requestRingOverLockScreen()
    fun requestCalendar(onResult: (Boolean) -> Unit = {})

    /** Lets the user pick someone from the phone's contacts. Null when they cancel. */
    fun pickContact(onResult: (PickedContact?) -> Unit)
}

/** Someone from the contacts. The birthday is only known when the contacts may be read and it's saved there. */
data class PickedContact(val name: String, val birthdayMonth: Int? = null, val birthdayDay: Int? = null)

/** Small settings that stay on this phone and are never synced. */
interface Preferences {
    /** False until the user finished or skipped the tutorial on first launch. */
    var tutorialDone: Boolean

    /** The optional daily notification with what can be done today. Off until the user turns it on. */
    var dailySummaryEnabled: Boolean

    var dailySummaryTime: LocalTime

    /** Calendars whose events the New reminder screen leaves out. All are shown until the user turns one off. */
    var hiddenCalendars: Set<String>
}

/** Wakes the phone for the daily summary. Null turns it off. */
fun interface DailySummaryAlarm {
    fun schedule(at: LocalTime?)
}
