package com.valentinschabschneider.rehminder.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.valentinschabschneider.rehminder.data.ReminderRepository
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.ReminderEngine
import com.valentinschabschneider.rehminder.domain.SNOOZE_LATER
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(repository: ReminderRepository, private val engine: ReminderEngine) : ViewModel() {
    /** Null while loading. */
    val reminders: StateFlow<List<Reminder>?> =
        repository.reminders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setDone(id: String, done: Boolean) {
        viewModelScope.launch { engine.setDone(id, done) }
    }

    fun later(id: String) {
        viewModelScope.launch { engine.snooze(id, SNOOZE_LATER) }
    }
}
