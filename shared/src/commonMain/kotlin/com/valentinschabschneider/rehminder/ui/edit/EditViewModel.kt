package com.valentinschabschneider.rehminder.ui.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.valentinschabschneider.rehminder.Device
import com.valentinschabschneider.rehminder.FoundPlace
import com.valentinschabschneider.rehminder.Preferences
import com.valentinschabschneider.rehminder.calendar.CALENDAR_DAYS_AHEAD
import com.valentinschabschneider.rehminder.calendar.CalendarEvent
import com.valentinschabschneider.rehminder.calendar.Calendars
import com.valentinschabschneider.rehminder.calendar.dueAt
import com.valentinschabschneider.rehminder.calendar.filledFrom
import com.valentinschabschneider.rehminder.calendar.locatedFirst
import com.valentinschabschneider.rehminder.PlaceSearch
import com.valentinschabschneider.rehminder.data.ReminderRepository
import com.valentinschabschneider.rehminder.domain.AlertState
import com.valentinschabschneider.rehminder.domain.AnyStore
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.MAX_NOTES_LENGTH
import com.valentinschabschneider.rehminder.domain.MAX_PLACE_NAME_LENGTH
import com.valentinschabschneider.rehminder.domain.Place
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.ReminderEngine
import com.valentinschabschneider.rehminder.domain.Trip
import com.valentinschabschneider.rehminder.domain.TripCheck
import com.valentinschabschneider.rehminder.domain.TripPlanner
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import com.valentinschabschneider.rehminder.domain.normalizeTitle
import com.valentinschabschneider.rehminder.parse.PlaceRequest
import com.valentinschabschneider.rehminder.parse.ReminderParser
import com.valentinschabschneider.rehminder.parse.understood
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.valentinschabschneider.rehminder.domain.DeadlineAction
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** What the form says about the leave time. */
sealed interface TripEstimate {
    data object Busy : TripEstimate
    data class LeaveAt(val time: Instant) : TripEstimate
    data object AlreadyThere : TripEstimate
    data object Unknown : TripEstimate
}

/** A round time at least an hour from now, as the first suggestion for arriving. */
internal fun nextFullHour(now: Instant): Instant {
    val hour = 1.hours.inWholeMilliseconds
    return Instant.fromEpochMilliseconds((now.toEpochMilliseconds() / hour + 2) * hour)
}

/** 11 pm today, or tomorrow when that is less than an hour away. */
internal fun tonightAt11(now: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): Instant {
    val today = now.toLocalDateTime(zone).date
    val tonight = today.atTime(23, 0).toInstant(zone)
    return if (tonight - now >= 1.hours) tonight else today.plus(1, DateTimeUnit.DAY).atTime(23, 0).toInstant(zone)
}

enum class DraftProblem { NoTitle, DeadlineBeforeStart, DeadlinePassed, TripWithoutPlace }

/** Turning a sentence into the form. */
enum class Understanding { Idle, Busy, Failed, NothingUnderstood }

fun Reminder.problem(now: Instant, original: Reminder?): DraftProblem? = when {
    normalizeTitle(title) == null -> DraftProblem.NoTitle
    trip != null && place == null -> DraftProblem.TripWithoutPlace
    trip != null -> if (trip.arriveBy <= now && trip != original?.trip) DraftProblem.DeadlinePassed else null
    deadline == null -> null
    notBefore != null && deadline <= notBefore -> DraftProblem.DeadlineBeforeStart
    // An overdue reminder can still be renamed without moving its deadline.
    deadline <= now && deadline != original?.deadline -> DraftProblem.DeadlinePassed
    else -> null
}

@OptIn(ExperimentalUuidApi::class)
class EditViewModel(
    id: String?,
    private val repository: ReminderRepository,
    private val engine: ReminderEngine,
    private val device: Device,
    private val placeSearch: PlaceSearch,
    private val parser: ReminderParser,
    /** The server only understands sentences for signed-in users. */
    val canUnderstand: Flow<Boolean>,
    private val trips: TripPlanner? = null,
    private val calendars: Calendars? = null,
    private val preferences: Preferences? = null,
) : ViewModel() {
    val isNew = id == null

    /** The saved version. Null for a new reminder. */
    var original: Reminder? = null
        private set

    private val mutableDraft = MutableStateFlow(if (isNew) Reminder(Uuid.random().toString(), title = "") else null)

    /** Null while loading. */
    val draft: StateFlow<Reminder?> = mutableDraft.asStateFlow()

    val places: StateFlow<List<Place>> =
        repository.places.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Places that another open reminder needs can't be deleted. */
    val usedPlaceIds: StateFlow<Set<String>> =
        repository.reminders.map { all -> all.filter { !it.isDone }.mapNotNull { it.place?.id }.toSet() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    init {
        if (id != null) viewModelScope.launch {
            original = repository.find(id)
            mutableDraft.value = original
        }
    }

    fun change(transform: (Reminder) -> Reminder) = mutableDraft.update { it?.let(transform) }

    /** The tutorial's example: pack the swim bag at home, and ring tonight at 11 pm if it isn't done. */
    fun startExample(title: String) = change {
        if (it.title.isNotEmpty()) it
        else it.copy(title = title, deadline = tonightAt11(Clock.System.now()), deadlineAction = DeadlineAction.Ring)
    }

    /** Null while there is nothing to estimate. */
    private val mutableEstimate = MutableStateFlow<TripEstimate?>(null)
    val estimate: StateFlow<TripEstimate?> = mutableEstimate.asStateFlow()

    init {
        viewModelScope.launch {
            draft.map { it?.takeIf { d -> d.trip != null && d.place != null }?.let { d -> d.trip to d.place } }
                .distinctUntilChanged()
                .collectLatest { key ->
                    val reminder = draft.value
                    if (key == null || reminder == null || trips == null) {
                        mutableEstimate.value = null
                        return@collectLatest
                    }
                    mutableEstimate.value = TripEstimate.Busy
                    // Waits until the user stops tapping, so that cycling through the options costs one lookup.
                    delay(600.milliseconds)
                    val result = trips.check(reminder.copy(alerts = AlertState()), Clock.System.now())
                    mutableEstimate.value = when (result) {
                        is TripCheck.LeaveAt -> TripEstimate.LeaveAt(result.time)
                        TripCheck.AlreadyThere -> TripEstimate.AlreadyThere
                        TripCheck.Unknown -> TripEstimate.Unknown
                    }
                }
        }
    }

    /** Turns the reminder into "be at the place by a time", or back. */
    fun setTrip(on: Boolean) {
        if (!on) return change { it.copy(trip = null) }
        viewModelScope.launch {
            val trip = Trip(arriveBy = nextFullHour(Clock.System.now()), mode = repository.usualTravelMode())
            change {
                it.copy(trip = trip, anyStore = null, notBefore = null, deadline = null, placeTrigger = PlaceTrigger.Arrive)
            }
        }
    }

    private val mutableUnderstanding = MutableStateFlow(Understanding.Idle)
    val understanding: StateFlow<Understanding> = mutableUnderstanding.asStateFlow()

    private val mutableSearchFor = MutableStateFlow<PlaceRequest?>(null)

    /** A place from the sentence that the user still has to pick or set up. */
    val searchFor: StateFlow<PlaceRequest?> = mutableSearchFor.asStateFlow()

    /** Fills the form from a spoken or typed sentence. Nothing is saved until the user taps Save. */
    fun understand(sentence: String, language: String) {
        if (sentence.isBlank() || mutableUnderstanding.value == Understanding.Busy) return
        mutableUnderstanding.value = Understanding.Busy
        viewModelScope.launch {
            val saved = repository.places.first().filter { it.isSaved }
            val parsed = parser.parse(sentence, language, saved)
            val current = draft.value
            if (parsed == null || current == null) {
                mutableUnderstanding.value = Understanding.Failed
                return@launch
            }
            val result = current.understood(parsed, saved, repository.usualTravelMode())
            if (result.reminder == current && result.placeRequest == null) {
                mutableUnderstanding.value = Understanding.NothingUnderstood
                return@launch
            }
            mutableDraft.value = result.reminder
            mutableSearchFor.value = result.placeRequest
            mutableUnderstanding.value = Understanding.Idle
        }
    }

    private val mutableEvents = MutableStateFlow<List<CalendarEvent>>(emptyList())

    /** Upcoming events the user can turn into this reminder. Empty without the calendar permission. */
    val events: StateFlow<List<CalendarEvent>> = mutableEvents.asStateFlow()

    /** Call again once the permission was given. */
    fun loadEvents() {
        val calendars = calendars ?: return
        if (!isNew) return
        viewModelScope.launch {
            val now = Clock.System.now()
            mutableEvents.value = calendars
                .upcoming(now, now + CALENDAR_DAYS_AHEAD, preferences?.hiddenCalendars.orEmpty())
                .filter { it.dueAt() > now }
                .locatedFirst()
        }
    }

    /** Fills the form from the event. With a location, the user then picks the place for it. */
    fun useEvent(event: CalendarEvent) {
        viewModelScope.launch {
            val mode = repository.usualTravelMode()
            change { it.filledFrom(event, mode) }
            event.location?.let { mutableSearchFor.value = PlaceRequest(query = it) }
        }
    }

    fun searchShown() {
        mutableSearchFor.value = null
    }

    fun save(onSaved: () -> Unit) {
        val reminder = draft.value ?: return
        val title = normalizeTitle(reminder.title) ?: return
        viewModelScope.launch {
            engine.save(reminder.copy(title = title, notes = reminder.notes.trim().take(MAX_NOTES_LENGTH).trim()))
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = draft.value?.id ?: return
        viewModelScope.launch {
            engine.delete(id)
            onDeleted()
        }
    }

    /**
     * Uses the place for this reminder. Only a saved place is offered again. A one-time place is stored
     * together with the reminder, so that nothing is left behind when the reminder isn't saved.
     */
    fun usePlace(name: String, location: GeoPoint, found: FoundPlace?, save: Boolean) {
        val place = Place(
            id = Uuid.random().toString(),
            name = name.trim().take(MAX_PLACE_NAME_LENGTH).trim(),
            location = location,
            googlePlaceId = found?.placeId,
            address = found?.address,
            isSaved = save,
            locationFetchedAt = found?.let { Clock.System.now() },
        )
        change { it.copy(place = place, anyStore = null) }
        if (save) viewModelScope.launch { repository.addPlace(place) }
    }

    /** "Any Billa" or "any supermarket". Stores only start a reminder on arrival. */
    fun useAnyStore(store: AnyStore) = change { it.copy(place = null, anyStore = store, placeTrigger = PlaceTrigger.Arrive) }

    fun deletePlace(place: Place) {
        change { if (it.place?.id == place.id) it.copy(place = null) else it }
        viewModelScope.launch { repository.deletePlace(place.id) }
    }

    suspend fun currentLocation(): GeoPoint? = device.currentLocation()

    suspend fun roughLocation(): GeoPoint? = device.roughLocation()

    val canSearch get() = placeSearch.isAvailable

    fun newSearchSession() = placeSearch.newSession()
}
