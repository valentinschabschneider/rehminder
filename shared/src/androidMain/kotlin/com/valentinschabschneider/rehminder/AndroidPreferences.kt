package com.valentinschabschneider.rehminder

import android.content.Context
import androidx.core.content.edit
import com.valentinschabschneider.rehminder.domain.DEFAULT_DAILY_SUMMARY_TIME
import kotlinx.datetime.LocalTime

class AndroidPreferences(context: Context) : Preferences {
    private val stored = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)

    override var tutorialDone: Boolean
        get() = stored.getBoolean(TUTORIAL_DONE, false)
        set(value) = stored.edit { putBoolean(TUTORIAL_DONE, value) }

    override var dailySummaryEnabled: Boolean
        get() = stored.getBoolean(DAILY_SUMMARY, false)
        set(value) = stored.edit { putBoolean(DAILY_SUMMARY, value) }

    override var dailySummaryTime: LocalTime
        get() = LocalTime.fromSecondOfDay(stored.getInt(DAILY_SUMMARY_TIME, DEFAULT_DAILY_SUMMARY_TIME.toSecondOfDay()))
        set(value) = stored.edit { putInt(DAILY_SUMMARY_TIME, value.toSecondOfDay()) }

    override var hiddenCalendars: Set<String>
        get() = stored.getStringSet(HIDDEN_CALENDARS, null).orEmpty().toSet()
        set(value) = stored.edit { putStringSet(HIDDEN_CALENDARS, value) }

    private companion object {
        const val TUTORIAL_DONE = "tutorial_done"
        const val DAILY_SUMMARY = "daily_summary"
        const val DAILY_SUMMARY_TIME = "daily_summary_time"
        const val HIDDEN_CALENDARS = "hidden_calendars"
    }
}
