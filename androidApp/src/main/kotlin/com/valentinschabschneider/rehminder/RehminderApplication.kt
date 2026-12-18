package com.valentinschabschneider.rehminder

import android.app.Application
import com.valentinschabschneider.rehminder.account.SyncWorker
import com.valentinschabschneider.rehminder.alerts.AndroidAlerts
import com.valentinschabschneider.rehminder.alerts.AndroidDailySummary
import com.valentinschabschneider.rehminder.alerts.ContainerOwner
import com.valentinschabschneider.rehminder.calendar.AndroidCalendars
import com.valentinschabschneider.rehminder.calendar.AndroidEventNotices
import com.valentinschabschneider.rehminder.places.AndroidPlaceSearch
import com.valentinschabschneider.rehminder.travel.androidRoutes

class RehminderApplication : Application(), ContainerOwner {
    override val alerts by lazy { AndroidAlerts(this) }
    override val container by lazy {
        AppContainer(
            createDatabase(this),
            alerts,
            AndroidDevice(this),
            AndroidPlaceSearch(this, BuildConfig.PLACES_API_KEY),
            // The same Google Cloud key as the place search.
            androidRoutes(this, BuildConfig.PLACES_API_KEY),
            AndroidPreferences(this),
            AndroidDailySummary(this),
            AndroidCalendars(this),
            AndroidEventNotices(this),
        )
            .apply { account.scheduler = SyncWorker.Scheduler(this@RehminderApplication) }
    }
}
