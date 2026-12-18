package com.valentinschabschneider.rehminder.parse

import com.valentinschabschneider.rehminder.domain.DeadlineAction
import com.valentinschabschneider.rehminder.domain.Place
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.Repeat
import com.valentinschabschneider.rehminder.domain.MAX_NOTES_LENGTH
import com.valentinschabschneider.rehminder.domain.TravelMode
import com.valentinschabschneider.rehminder.domain.Trip
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The longest sentence the server accepts. */
const val MAX_SENTENCE_LENGTH = 500

@Serializable
private class ParseRequest(
    val text: String,
    val now: String,
    val timeZone: String,
    val language: String,
    val savedPlaces: List<String>,
)

/** What the server understood. Every field may be missing, which means "leave it as it is". */
@Serializable
data class ParsedReminder(
    val title: String? = null,
    val notes: String? = null,
    val notBefore: String? = null,
    val deadline: String? = null,
    val deadlineAction: String? = null,
    val place: ParsedPlace? = null,
    val placeTrigger: String? = null,
    /** "Be at the place by this time": makes the reminder a trip. */
    val arriveBy: String? = null,
    val travelMode: String? = null,
    /** As stored, such as "daily" or "weekly:MONDAY,FRIDAY". */
    val repeat: String? = null,
)

/**
 * One of the saved places ([kind] "saved", with [name]), a store to search for ("search", with [query]),
 * or a personal place such as home that isn't saved yet ("new", with the [name] to save it under).
 */
@Serializable
data class ParsedPlace(val kind: String, val name: String? = null, val query: String? = null)

/** A place the user still has to set up: what to search for, and the name to save it under, if any. */
data class PlaceRequest(val query: String = "", val name: String? = null)

/** A reminder filled in from a sentence, and the place the user still has to pick, if any. */
data class Understood(val reminder: Reminder, val placeRequest: PlaceRequest?)

/** Turns a spoken or typed sentence into a reminder, with the server function parse-reminder. */
class ReminderParser(private val supabase: SupabaseClient, private val clock: Clock = Clock.System) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Null when the server couldn't be reached or refused. Only works for a signed-in user. */
    suspend fun parse(text: String, language: String, savedPlaces: List<Place>): ParsedReminder? = try {
        val response = supabase.functions.invoke(
            "parse-reminder",
            body = ParseRequest(
                text = text.trim().take(MAX_SENTENCE_LENGTH),
                now = clock.now().toString(),
                timeZone = TimeZone.currentSystemDefault().id,
                language = language,
                savedPlaces = savedPlaces.map { it.name }.distinct().take(50),
            ),
        )
        json.decodeFromString<ParsedReminder>(response.bodyAsText())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/**
 * Puts what was understood into the draft. Anything not understood keeps its current value.
 * A saved place is used directly; any other place has to be picked in the place search.
 * A trigger without a place stays as it is: it is applied when the user picks the place.
 */
/** [usualMode] is how the user travelled last time, for a trip sentence that doesn't say. */
fun Reminder.understood(
    parsed: ParsedReminder,
    savedPlaces: List<Place>,
    usualMode: TravelMode = TravelMode.Transit,
): Understood {
    val saved = parsed.place?.takeIf { it.kind == "saved" }?.name?.let { name ->
        savedPlaces.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
    }
    val request = when {
        saved != null || parsed.place == null -> null
        parsed.place.kind == "search" -> parsed.place.query?.trim()?.ifEmpty { null }?.let { PlaceRequest(query = it) }
        parsed.place.kind == "new" -> parsed.place.name?.trim()?.ifEmpty { null }?.let { PlaceRequest(name = it) }
        else -> null
    }
    val trigger = when (parsed.placeTrigger) {
        "leave" -> PlaceTrigger.Leave
        "arrive" -> PlaceTrigger.Arrive
        else -> null
    }
    val arriveBy = parsed.arriveBy.toInstant()
    val mode = when (parsed.travelMode) {
        "drive" -> TravelMode.Drive
        "transit" -> TravelMode.Transit
        "bicycle" -> TravelMode.Bicycle
        "walk" -> TravelMode.Walk
        else -> null
    }
    val filled = copy(
        title = parsed.title?.trim()?.ifEmpty { null } ?: title,
        notes = parsed.notes?.trim()?.take(MAX_NOTES_LENGTH)?.ifEmpty { null } ?: notes,
        notBefore = parsed.notBefore.toInstant() ?: notBefore,
        deadline = parsed.deadline.toInstant() ?: deadline,
        deadlineAction = when (parsed.deadlineAction) {
            "ring" -> DeadlineAction.Ring
            "notify" -> DeadlineAction.Notify
            else -> deadlineAction
        },
        place = saved ?: place,
        anyStore = if (saved != null) null else anyStore,
        placeTrigger = trigger ?: placeTrigger,
        repeat = Repeat.parse(parsed.repeat) ?: repeat,
    )
    // A trip has no start or deadline of its own: the phone works out when to leave.
    val reminder = if (arriveBy == null) {
        // A sentence with its own start or deadline isn't a trip (any more).
        if (filled.notBefore != notBefore || filled.deadline != deadline) filled.copy(trip = null) else filled
    } else {
        val trip = trip?.copy(arriveBy = arriveBy, mode = mode ?: trip.mode)
            ?: Trip(arriveBy, mode ?: usualMode)
        filled.copy(trip = trip, anyStore = null, notBefore = null, deadline = null, placeTrigger = PlaceTrigger.Arrive)
    }
    return Understood(reminder, request)
}

private fun String?.toInstant(): Instant? = this?.let { runCatching { Instant.parse(it) }.getOrNull() }
