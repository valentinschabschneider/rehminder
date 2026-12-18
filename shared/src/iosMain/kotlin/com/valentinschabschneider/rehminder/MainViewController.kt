package com.valentinschabschneider.rehminder

import androidx.compose.ui.window.ComposeUIViewController
import com.valentinschabschneider.rehminder.account.GoogleSignIn
import com.valentinschabschneider.rehminder.domain.Alert
import com.valentinschabschneider.rehminder.domain.AlertPlatform
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.Place
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.TravelTimes
import com.valentinschabschneider.rehminder.domain.Trip
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem
import platform.Foundation.NSUserDefaults
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.UIKit.UIViewController
import kotlin.time.Instant

private val container by lazy {
    AppContainer(
        database = createDatabase(),
        alerts = NoAlerts,
        device = IosDevice,
        placeSearch = NoPlaceSearch,
        travelTimes = NoTravelTimes,
        preferences = UserDefaultsPreferences,
    )
}

@Suppress("unused", "FunctionName") // Called from Swift.
fun MainViewController(): UIViewController = ComposeUIViewController {
    App(container, NoPermissions, GoogleSignIn { null })
}

// Everything below is a placeholder until iOS gets alarms, notifications, places and sign-in.

private object NoAlerts : AlertPlatform {
    override suspend fun show(reminder: Reminder, alert: Alert) {}
    override fun hide(reminderId: String) {}
    override fun wakeUpAt(time: Instant?, rings: Boolean) {}
    override suspend fun watchPlaces(reminders: List<Reminder>) {}
}

private object NoPlaceSearch : PlaceSearch {
    override val isAvailable = false
    override fun newSession() = object : PlaceSearchSession {
        override suspend fun suggest(query: String, near: GeoPoint?): List<Suggestion>? = null
        override suspend fun choose(suggestion: Suggestion): FoundPlace? = null
    }
    override suspend fun refresh(placeId: String): FoundPlace? = null
}

private object NoTravelTimes : TravelTimes {
    override suspend fun leaveAt(from: GeoPoint, to: GeoPoint, trip: Trip, now: Instant, previous: Instant?): Instant? =
        null
}

private object NoPermissions : DevicePermissions {
    override val notifications = false
    override val location = false
    override val backgroundLocation = false
    override val locationTurnedOn = false
    override val ringOverLockScreen = false
    override fun requestNotifications() {}
    override fun requestLocation(onResult: (Boolean) -> Unit) = onResult(false)
    override fun requestBackgroundLocation() {}
    override fun turnOnLocation() {}
    override fun requestRingOverLockScreen() {}
}

private object UserDefaultsPreferences : Preferences {
    private val defaults = NSUserDefaults.standardUserDefaults
    override var tutorialDone: Boolean
        get() = defaults.boolForKey("tutorialDone")
        set(value) = defaults.setBool(value, "tutorialDone")
}

private object IosDevice : Device {
    private val timeFormatter = NSDateFormatter().apply {
        dateStyle = NSDateFormatterNoStyle
        timeStyle = NSDateFormatterShortStyle
    }
    private val dateFormatter = NSDateFormatter().apply {
        locale = NSLocale.currentLocale
        setLocalizedDateFormatFromTemplate("EEEMMMd")
    }

    private fun Instant.toNSDate() = NSDate.dateWithTimeIntervalSince1970(toEpochMilliseconds() / 1000.0)

    override fun formatTime(time: Instant): String = timeFormatter.stringFromDate(time.toNSDate())
    override fun formatDate(time: Instant): String = dateFormatter.stringFromDate(time.toNSDate())

    override fun mapUri(place: Place): String {
        val components = NSURLComponents(string = "https://maps.apple.com/")
        components.queryItems = listOf(
            NSURLQueryItem(name = "ll", value = "${place.location.latitude},${place.location.longitude}"),
            NSURLQueryItem(name = "q", value = place.name),
        )
        return components.URL?.absoluteString ?: "https://maps.apple.com/"
    }

    override suspend fun currentLocation(): GeoPoint? = null
    override suspend fun roughLocation(): GeoPoint? = null
}
