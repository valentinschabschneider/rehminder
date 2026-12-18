package com.valentinschabschneider.rehminder

import com.valentinschabschneider.rehminder.account.Account
import com.valentinschabschneider.rehminder.calendar.Calendars
import com.valentinschabschneider.rehminder.calendar.EventFollower
import com.valentinschabschneider.rehminder.calendar.EventNotices
import com.valentinschabschneider.rehminder.data.AppDatabase
import com.valentinschabschneider.rehminder.data.ReminderRepository
import com.valentinschabschneider.rehminder.domain.AlertPlatform
import com.valentinschabschneider.rehminder.domain.PlaceRefresher
import com.valentinschabschneider.rehminder.domain.ReminderEngine
import com.valentinschabschneider.rehminder.domain.TravelTimes
import com.valentinschabschneider.rehminder.domain.TripPlanner
import com.valentinschabschneider.rehminder.sync.SupabaseRemote
import com.valentinschabschneider.rehminder.sync.Syncer
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.functions.Functions
import com.valentinschabschneider.rehminder.parse.ReminderParser
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.serializer.KotlinXSerializer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json

// Both are meant to be public. Row level security protects the data, see supabase/migrations.
private const val SUPABASE_URL = "https://lfbkfasvzpgafbwxsrfc.supabase.co"
private const val SUPABASE_KEY = "sb_publishable_kwIqkI4lgATwdOiAcRjPqw_fN6L-4su"

/** The web client from Google Cloud. Google puts it into the ID token, and Supabase checks it. */
const val GOOGLE_WEB_CLIENT_ID = "878409811565-7iegoh1g96472r6v0oeglfn3kh031q0v.apps.googleusercontent.com"

/** Wires the app together. Created once per process by each platform. */
class AppContainer(
    database: AppDatabase,
    alerts: AlertPlatform,
    val device: Device,
    val placeSearch: PlaceSearch,
    travelTimes: TravelTimes,
    val preferences: Preferences,
    dailySummaryAlarm: DailySummaryAlarm,
    val calendars: Calendars,
    eventNotices: EventNotices,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val supabase = createSupabaseClient(SUPABASE_URL, SUPABASE_KEY) {
        // Uploads must name every column, also the empty ones, so that rows in one batch have the same keys.
        defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true; explicitNulls = true })
        install(Auth)
        install(Postgrest)
        install(Functions)
    }

    /** Turns spoken or typed sentences into reminders. Needs the sign-in. */
    val reminderParser = ReminderParser(supabase)

    val repository = ReminderRepository(database.reminderDao())
    /** Uses the exact position, or the last known one when that takes too long. */
    val tripPlanner = TripPlanner(travelTimes) { device.currentLocation() ?: device.roughLocation() }
    val engine = ReminderEngine(repository, alerts, trips = tripPlanner)
    val placeRefresher = PlaceRefresher(repository, placeSearch, engine)
    val dailySummary = DailySummarySettings(preferences, dailySummaryAlarm)
    val eventFollower = EventFollower(repository, calendars, engine, eventNotices)
    val account = Account(
        supabase,
        Syncer(database.syncDao(), SupabaseRemote(supabase)),
        database.syncDao(),
        engine,
        alerts,
        scope,
    )
}
