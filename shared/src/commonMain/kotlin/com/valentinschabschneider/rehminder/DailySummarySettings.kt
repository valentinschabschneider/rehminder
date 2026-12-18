package com.valentinschabschneider.rehminder

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalTime

/** Turns the daily summary on or off and keeps its alarm in step with the setting. */
class DailySummarySettings(private val preferences: Preferences, private val alarm: DailySummaryAlarm) {
    data class State(val enabled: Boolean, val time: LocalTime)

    private val _state = MutableStateFlow(State(preferences.dailySummaryEnabled, preferences.dailySummaryTime))
    val state: StateFlow<State> = _state.asStateFlow()

    fun set(enabled: Boolean = state.value.enabled, time: LocalTime = state.value.time) {
        preferences.dailySummaryEnabled = enabled
        preferences.dailySummaryTime = time
        _state.value = State(enabled, time)
        alarm.schedule(time.takeIf { enabled })
    }
}
