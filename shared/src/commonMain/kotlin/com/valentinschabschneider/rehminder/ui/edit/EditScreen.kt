package com.valentinschabschneider.rehminder.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.valentinschabschneider.rehminder.DevicePermissions
import com.valentinschabschneider.rehminder.domain.DeadlineAction
import com.valentinschabschneider.rehminder.domain.Nag
import com.valentinschabschneider.rehminder.domain.daysBefore
import com.valentinschabschneider.rehminder.ui.dueBeforeText
import com.valentinschabschneider.rehminder.ui.occasionDateText
import com.valentinschabschneider.rehminder.ui.startBeforeText
import rehminder.shared.generated.resources.occasion_add
import rehminder.shared.generated.resources.occasion_next
import rehminder.shared.generated.resources.occasion_sentence
import com.valentinschabschneider.rehminder.ui.repeatDate
import com.valentinschabschneider.rehminder.ui.repeatText
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.parse.PlaceRequest
import com.valentinschabschneider.rehminder.ui.AppIcons
import com.valentinschabschneider.rehminder.ui.OpenMapButton
import com.valentinschabschneider.rehminder.ui.momentText
import com.valentinschabschneider.rehminder.ui.placeText
import com.valentinschabschneider.rehminder.ui.rides
import com.valentinschabschneider.rehminder.ui.rememberNow
import kotlin.time.Instant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.back
import rehminder.shared.generated.resources.cancel
import rehminder.shared.generated.resources.delete
import rehminder.shared.generated.resources.delete_reminder_question
import rehminder.shared.generated.resources.problem_deadline_before_start
import rehminder.shared.generated.resources.problem_deadline_passed
import rehminder.shared.generated.resources.reminder_edit
import rehminder.shared.generated.resources.reminder_new
import rehminder.shared.generated.resources.reminder_save
import rehminder.shared.generated.resources.nag_gently
import rehminder.shared.generated.resources.nag_hard
import rehminder.shared.generated.resources.nag_off
import rehminder.shared.generated.resources.nag_sentence
import rehminder.shared.generated.resources.sentence_add_deadline
import rehminder.shared.generated.resources.sentence_anytime
import rehminder.shared.generated.resources.sentence_anywhere
import rehminder.shared.generated.resources.sentence_arrive
import rehminder.shared.generated.resources.sentence_by
import rehminder.shared.generated.resources.sentence_deadline
import rehminder.shared.generated.resources.sentence_from
import rehminder.shared.generated.resources.sentence_leave
import rehminder.shared.generated.resources.sentence_no_alert
import rehminder.shared.generated.resources.sentence_notify
import rehminder.shared.generated.resources.sentence_ring
import rehminder.shared.generated.resources.sentence_start
import rehminder.shared.generated.resources.sentence_when
import rehminder.shared.generated.resources.title_example
import com.valentinschabschneider.rehminder.domain.MAX_NOTES_LENGTH
import com.valentinschabschneider.rehminder.domain.TravelMode
import com.valentinschabschneider.rehminder.domain.Trip
import kotlin.time.Duration.Companion.minutes
import rehminder.shared.generated.resources.trip_add
import rehminder.shared.generated.resources.trip_buffer
import rehminder.shared.generated.resources.trip_buffer_none
import rehminder.shared.generated.resources.notes_hint
import rehminder.shared.generated.resources.trip_estimate
import rehminder.shared.generated.resources.trip_estimate_ride
import rehminder.shared.generated.resources.trip_estimating
import rehminder.shared.generated.resources.trip_mode_bicycle
import rehminder.shared.generated.resources.trip_mode_drive
import rehminder.shared.generated.resources.trip_mode_transit
import rehminder.shared.generated.resources.trip_mode_walk
import rehminder.shared.generated.resources.trip_needs_place
import rehminder.shared.generated.resources.trip_pick_place
import rehminder.shared.generated.resources.trip_remove
import rehminder.shared.generated.resources.trip_sentence
import rehminder.shared.generated.resources.trip_there
import rehminder.shared.generated.resources.trip_travel
import rehminder.shared.generated.resources.trip_unknown
import com.valentinschabschneider.rehminder.ui.tutorial.CoachBubble
import com.valentinschabschneider.rehminder.ui.tutorial.PermissionExplainer
import com.valentinschabschneider.rehminder.ui.tutorial.TutorialStep
import rehminder.shared.generated.resources.tutorial_example_title
import rehminder.shared.generated.resources.tutorial_home
import rehminder.shared.generated.resources.tutorial_location_steps
import rehminder.shared.generated.resources.tutorial_location_text
import rehminder.shared.generated.resources.tutorial_location_title
import rehminder.shared.generated.resources.tutorial_ring_text
import rehminder.shared.generated.resources.tutorial_ring_title
import rehminder.shared.generated.resources.tutorial_skip
import rehminder.shared.generated.resources.tutorial_step_deadline
import rehminder.shared.generated.resources.tutorial_step_place
import rehminder.shared.generated.resources.tutorial_step_save
import rehminder.shared.generated.resources.tutorial_step_title

private enum class Sheet { Place, Start, Deadline, Arrive, Repeat, Occasion }

/** A permission that the tutorial explains before Android asks for it. */
private enum class Explain { Location, Ring }

/** The corners of the title, the sentence and the notes fields. */
internal val FieldShape = RoundedCornerShape(8.dp)

/** Tapping the buffer goes through these. */
private val TRIP_BUFFERS = listOf(0, 5, 10, 15, 30).map { it.minutes }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(
    viewModel: EditViewModel,
    permissions: DevicePermissions,
    onClose: () -> Unit,
    /** Walks through an example reminder on first launch. */
    tutorial: Boolean = false,
    onSkipTutorial: () -> Unit = onClose,
    onSaved: () -> Unit = onClose,
) {
    val loaded by viewModel.draft.collectAsStateWithLifecycle()
    val now = rememberNow()
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val draft = loaded
    val estimate by viewModel.estimate.collectAsStateWithLifecycle()
    val problem = draft?.problem(now, viewModel.original)
    // A place named in a spoken or typed sentence: the user picks the right store, or sets up home.
    val searchFor by viewModel.searchFor.collectAsStateWithLifecycle()
    var placeQuery by remember { mutableStateOf<PlaceRequest?>(null) }
    LaunchedEffect(searchFor) {
        searchFor?.let {
            placeQuery = it
            sheet = Sheet.Place
            viewModel.searchShown()
        }
    }

    var step by rememberSaveable { mutableStateOf(TutorialStep.Title) }
    var explain by rememberSaveable { mutableStateOf<Explain?>(null) }
    val places by viewModel.places.collectAsStateWithLifecycle()
    val exampleTitle = stringResource(Res.string.tutorial_example_title)
    val homeName = stringResource(Res.string.tutorial_home)
    if (tutorial) {
        LaunchedEffect(Unit) { viewModel.startExample(exampleTitle) }
        LaunchedEffect(draft?.hasPlace) { if (draft?.hasPlace == true && step <= TutorialStep.Place) step = TutorialStep.Deadline }
    }
    fun openPlace() {
        // Without saved places, the tutorial goes straight to setting up home.
        if (tutorial && places.none { it.isSaved }) placeQuery = PlaceRequest(name = homeName)
        sheet = Sheet.Place
    }
    val openSheet: (Sheet) -> Unit = {
        when {
            it != Sheet.Place -> sheet = it
            tutorial && !(permissions.location && permissions.backgroundLocation) -> explain = Explain.Location
            else -> openPlace()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val title = if (viewModel.isNew) Res.string.reminder_new else Res.string.reminder_edit
                    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(AppIcons.Back, stringResource(Res.string.back)) }
                },
                actions = {
                    if (tutorial) {
                        TextButton(onClick = onSkipTutorial) { Text(stringResource(Res.string.tutorial_skip)) }
                    }
                    if (!viewModel.isNew) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(AppIcons.Delete, stringResource(Res.string.delete))
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (draft == null) return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .padding(horizontal = 24.dp),
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                if (viewModel.isNew && !tutorial) {
                    SentenceInput(viewModel, Modifier.padding(bottom = 16.dp))
                    // Once an event filled in the form, the list has done its job.
                    if (draft.linkedEvent == null) CalendarEvents(viewModel, permissions, Modifier.padding(bottom = 16.dp))
                }
                Sentence(
                    draft,
                    now,
                    focusTitle = viewModel.isNew && !tutorial,
                    onTitleChange = { title -> viewModel.change { it.copy(title = title) } },
                    onOpenSheet = openSheet,
                    onToggleAction = {
                        viewModel.change {
                            val ring = it.deadlineAction == DeadlineAction.Ring
                            it.copy(deadlineAction = if (ring) DeadlineAction.Notify else DeadlineAction.Ring)
                        }
                    },
                    onToggleNag = { viewModel.change { it.copy(nag = Nag.entries[(it.nag.ordinal + 1) % Nag.entries.size]) } },
                    onChangeTrip = { change -> viewModel.change { it.copy(trip = it.trip?.let(change)) } },
                )
                if (tutorial) {
                    val ring = stringResource(Res.string.sentence_ring)
                    val bubble: Pair<String, (() -> Unit)?> = when (step) {
                        TutorialStep.Title -> stringResource(Res.string.tutorial_step_title) to { step = TutorialStep.Place }
                        TutorialStep.Place -> stringResource(
                            Res.string.tutorial_step_place,
                            stringResource(Res.string.sentence_anywhere),
                        ) to { step = TutorialStep.Deadline }
                        TutorialStep.Deadline -> stringResource(
                            Res.string.tutorial_step_deadline,
                            draft.deadline?.let { stringResource(Res.string.sentence_by, momentText(it, now, short = true)) }
                                ?: "",
                            ring,
                        ) to {
                            val rings = draft.deadline != null && draft.deadlineAction == DeadlineAction.Ring
                            if (rings && !permissions.ringOverLockScreen) {
                                explain = Explain.Ring
                            } else {
                                step = TutorialStep.Save
                            }
                        }
                        TutorialStep.Save -> stringResource(Res.string.tutorial_step_save) to null
                    }
                    CoachBubble(step, bubble.first, bubble.second, Modifier.padding(top = 24.dp))
                }
                Details(draft, problem, estimate, now)
                if (!tutorial) {
                    TextButton(
                        onClick = { viewModel.setTrip(draft.trip == null) },
                        modifier = Modifier.padding(top = 8.dp),
                    ) { Text(stringResource(if (draft.trip == null) Res.string.trip_add else Res.string.trip_remove)) }
                    if (draft.trip == null && draft.occasion == null) {
                        TextButton(onClick = { sheet = Sheet.Occasion }) { Text(stringResource(Res.string.occasion_add)) }
                    }
                    NotesField(draft.notes) { notes -> viewModel.change { it.copy(notes = notes) } }
                }
            }
            Button(
                onClick = {
                    if (tutorial && !permissions.notifications) permissions.requestNotifications()
                    viewModel.save(onSaved)
                },
                enabled = problem == null,
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).heightIn(min = 60.dp),
            ) { Text(stringResource(Res.string.reminder_save), style = MaterialTheme.typography.titleMedium) }
        }

        when (sheet) {
            Sheet.Place -> PlaceSheet(
                viewModel,
                draft,
                permissions,
                request = placeQuery,
                onClose = {
                    sheet = null
                    placeQuery = null
                },
            )
            Sheet.Start -> TimeSheet(
                now,
                kind = TimeKind.Start,
                selected = draft.notBefore,
                onSelect = { time -> viewModel.change { it.copy(notBefore = time) } },
                onClose = { sheet = null },
            )
            Sheet.Deadline -> TimeSheet(
                now,
                kind = TimeKind.Deadline,
                selected = draft.deadline,
                onSelect = { time -> viewModel.change { it.copy(deadline = time) } },
                onClose = { sheet = null },
            )
            Sheet.Arrive -> TimeSheet(
                now,
                kind = TimeKind.Arrive,
                selected = draft.trip?.arriveBy,
                onSelect = { time ->
                    if (time == null) viewModel.setTrip(false)
                    else viewModel.change { it.copy(trip = it.trip?.copy(arriveBy = time)) }
                },
                onClose = { sheet = null },
            )
            Sheet.Occasion -> OccasionSheet(
                draft,
                permissions,
                onSelect = { changed -> viewModel.change { changed } },
                onClose = { sheet = null },
            )
            Sheet.Repeat -> RepeatSheet(
                draft.repeat,
                date = draft.repeatDate() ?: Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
                onSelect = { repeat -> viewModel.change { it.copy(repeat = repeat) } },
                onClose = { sheet = null },
            )
            null -> Unit
        }
    }

    when (explain) {
        Explain.Location -> PermissionExplainer(
            AppIcons.Pin,
            Res.string.tutorial_location_title,
            Res.string.tutorial_location_text,
            Res.string.tutorial_location_steps,
            onContinue = {
                explain = null
                if (!permissions.location) {
                    permissions.requestLocation { granted ->
                        if (granted && !permissions.backgroundLocation) permissions.requestBackgroundLocation()
                        openPlace()
                    }
                } else {
                    permissions.requestBackgroundLocation()
                    openPlace()
                }
            },
            onNotNow = {
                explain = null
                openPlace()
            },
        )
        Explain.Ring -> PermissionExplainer(
            AppIcons.Bell,
            Res.string.tutorial_ring_title,
            Res.string.tutorial_ring_text,
            steps = null,
            onContinue = {
                explain = null
                step = TutorialStep.Save
                permissions.requestRingOverLockScreen()
            },
            onNotNow = {
                explain = null
                step = TutorialStep.Save
            },
        )
        null -> Unit
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(Res.string.delete_reminder_question)) },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(onClose) }) { Text(stringResource(Res.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
}

@Composable
private fun Sentence(
    draft: Reminder,
    now: Instant,
    focusTitle: Boolean,
    onTitleChange: (String) -> Unit,
    onOpenSheet: (Sheet) -> Unit,
    onToggleAction: () -> Unit,
    onToggleNag: () -> Unit,
    onChangeTrip: ((Trip) -> Trip) -> Unit,
) {
    val style = MaterialTheme.typography.headlineMedium.copy(
        color = MaterialTheme.colorScheme.onSurface,
        lineHeight = 46.sp,
    )
    Text(stringResource(Res.string.sentence_start), style = style)
    TitleField(draft.title, style, focusTitle, onTitleChange)

    if (draft.trip != null) {
        TripSentence(draft, draft.trip, now, style, onOpenSheet, onChangeTrip)
        return RepeatSentence(draft, style, onOpenSheet)
    }

    val placeName = placeText(draft)
    val where = when {
        placeName == null -> stringResource(Res.string.sentence_anywhere)
        draft.placeTrigger == PlaceTrigger.Leave -> stringResource(Res.string.sentence_leave, placeName)
        else -> stringResource(Res.string.sentence_arrive, placeName)
    }
    val zone = TimeZone.currentSystemDefault()
    val occasion = draft.occasion
    if (occasion != null) {
        Text(
            fillIn(
                stringResource(Res.string.occasion_sentence),
                Blank(occasion.name) { onOpenSheet(Sheet.Occasion) },
                Blank(occasionDateText(occasion.date)) { onOpenSheet(Sheet.Occasion) },
            ),
            Modifier.padding(top = 8.dp),
            style = style,
        )
    }
    val startBefore = draft.notBefore?.let { occasion?.daysBefore(it, zone) }
    val start = when {
        startBefore != null -> startBeforeText(startBefore)
        draft.notBefore != null -> stringResource(Res.string.sentence_from, momentText(draft.notBefore, now, short = true))
        else -> stringResource(Res.string.sentence_anytime)
    }
    Text(
        fillIn(
            stringResource(Res.string.sentence_when),
            Blank(where) { onOpenSheet(Sheet.Place) },
            Blank(start) { onOpenSheet(Sheet.Start) },
        ),
        Modifier.padding(top = 8.dp),
        style = style,
    )

    val deadline = if (draft.deadline == null) {
        fillIn("%1\$s", Blank(stringResource(Res.string.sentence_add_deadline)) { onOpenSheet(Sheet.Deadline) })
    } else {
        val action = when (draft.deadlineAction) {
            DeadlineAction.Ring -> Res.string.sentence_ring
            DeadlineAction.Notify -> Res.string.sentence_notify
        }
        fillIn(
            stringResource(Res.string.sentence_deadline),
            Blank(
                draft.occasion?.daysBefore(draft.deadline, zone)?.let { dueBeforeText(it) }
                    ?: stringResource(Res.string.sentence_by, momentText(draft.deadline, now, short = true)),
            ) { onOpenSheet(Sheet.Deadline) },
            Blank(stringResource(action), onToggleAction),
        )
    }
    Text(deadline, Modifier.padding(top = 16.dp), style = style)

    if (draft.deadline != null) {
        val nag = when (draft.nag) {
            Nag.Off -> Res.string.nag_off
            Nag.Gently -> Res.string.nag_gently
            Nag.Hard -> Res.string.nag_hard
        }
        Text(
            fillIn(stringResource(Res.string.nag_sentence), Blank(stringResource(nag), onToggleNag)),
            Modifier.padding(top = 16.dp),
            style = style,
        )
    }
    RepeatSentence(draft, style, onOpenSheet)
    if (occasion != null && draft.deadline != null) {
        val from = draft.notBefore?.let { momentText(it, now) } ?: stringResource(Res.string.sentence_anytime)
        Text(
            stringResource(Res.string.occasion_next, from, momentText(draft.deadline, now)),
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** "Every Tuesday." Only once there's a time that the next times can be counted from. */
@Composable
private fun RepeatSentence(draft: Reminder, style: TextStyle, onOpenSheet: (Sheet) -> Unit) {
    val date = draft.repeatDate() ?: return
    val text = repeatText(draft.repeat, date).replaceFirstChar { it.uppercase() }
    Text(fillIn("%1\$s.", Blank(text) { onOpenSheet(Sheet.Repeat) }), Modifier.padding(top = 16.dp), style = style)
}

@Composable
private fun TripSentence(
    draft: Reminder,
    trip: Trip,
    now: Instant,
    style: TextStyle,
    onOpenSheet: (Sheet) -> Unit,
    onChange: ((Trip) -> Trip) -> Unit,
) {
    val place = draft.place?.name ?: stringResource(Res.string.trip_pick_place)
    Text(
        fillIn(
            stringResource(Res.string.trip_sentence),
            Blank(place) { onOpenSheet(Sheet.Place) },
            Blank(stringResource(Res.string.sentence_by, momentText(trip.arriveBy, now, short = true))) {
                onOpenSheet(Sheet.Arrive)
            },
        ),
        Modifier.padding(top = 8.dp),
        style = style,
    )
    val mode = when (trip.mode) {
        TravelMode.Drive -> Res.string.trip_mode_drive
        TravelMode.Transit -> Res.string.trip_mode_transit
        TravelMode.Bicycle -> Res.string.trip_mode_bicycle
        TravelMode.Walk -> Res.string.trip_mode_walk
    }
    val minutes = trip.buffer.inWholeMinutes
    val buffer = if (minutes == 0L) {
        stringResource(Res.string.trip_buffer_none)
    } else {
        stringResource(Res.string.trip_buffer, minutes.toString())
    }
    Text(
        fillIn(
            stringResource(Res.string.trip_travel),
            Blank(stringResource(mode)) {
                onChange { it.copy(mode = TravelMode.entries[(it.mode.ordinal + 1) % TravelMode.entries.size]) }
            },
            Blank(buffer) {
                onChange { t -> t.copy(buffer = TRIP_BUFFERS.firstOrNull { it > t.buffer } ?: TRIP_BUFFERS.first()) }
            },
        ),
        Modifier.padding(top = 16.dp),
        style = style,
    )
}

@Composable
private fun TitleField(title: String, style: TextStyle, focus: Boolean, onChange: (String) -> Unit) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val example = stringResource(Res.string.title_example)
    if (focus) LaunchedEffect(Unit) { if (title.isEmpty()) focusRequester.requestFocus() }
    BasicTextField(
        value = title,
        // A title is one line of text, even when several lines are pasted.
        onValueChange = { onChange(it.replace('\n', ' ')) },
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .semantics { if (title.isEmpty()) contentDescription = example },
        textStyle = style.copy(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { field ->
            Column(
                Modifier
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        FieldShape.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
                    ),
            ) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    if (title.isEmpty()) {
                        Text(example, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    field()
                }
                HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.primary)
            }
        },
    )
}

@Composable
private fun NotesField(notes: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = notes,
        onValueChange = { onChange(it.take(MAX_NOTES_LENGTH)) },
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        placeholder = { Text(stringResource(Res.string.notes_hint)) },
        minLines = 3,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
        shape = FieldShape,
    )
}

@Composable
private fun Details(draft: Reminder, problem: DraftProblem?, estimate: TripEstimate?, now: Instant) {
    if (draft.place != null) OpenMapButton(draft.place, Modifier.padding(top = 16.dp))
    val message = when (problem) {
        DraftProblem.DeadlineBeforeStart -> Res.string.problem_deadline_before_start
        DraftProblem.DeadlinePassed -> Res.string.problem_deadline_passed
        DraftProblem.TripWithoutPlace -> Res.string.trip_needs_place
        else -> null
    }
    val estimateText = when (estimate) {
        null -> null
        TripEstimate.Busy -> stringResource(Res.string.trip_estimating)
        is TripEstimate.LeaveAt -> stringResource(
            if (draft.trip?.mode?.rides == true) Res.string.trip_estimate_ride else Res.string.trip_estimate,
            momentText(estimate.time, now),
        )
        TripEstimate.AlreadyThere -> stringResource(Res.string.trip_there)
        TripEstimate.Unknown -> stringResource(Res.string.trip_unknown)
    }
    when {
        message != null -> Text(
            stringResource(message),
            Modifier.padding(top = 16.dp),
            color = MaterialTheme.colorScheme.error,
        )
        estimateText != null && problem == null -> Text(
            estimateText,
            Modifier.padding(top = 16.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        !draft.hasPlace && draft.notBefore == null && draft.deadline == null && draft.trip == null -> Text(
            stringResource(Res.string.sentence_no_alert),
            Modifier.padding(top = 16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A part of the sentence that the user taps to change it. */
private class Blank(val text: String, val onClick: () -> Unit)

/** Puts the blanks into the translated sentence, which decides their order. */
@Composable
private fun fillIn(sentence: String, vararg blanks: Blank): AnnotatedString {
    val linkStyle = TextLinkStyles(
        SpanStyle(
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            background = MaterialTheme.colorScheme.primaryContainer,
            textDecoration = TextDecoration.Underline,
        ),
    )
    return buildAnnotatedString {
        var position = 0
        Regex("%(\\d)\\\$s").findAll(sentence).forEach { match ->
            append(sentence.substring(position, match.range.first))
            val blank = blanks[match.groupValues[1].toInt() - 1]
            withLink(LinkAnnotation.Clickable(blank.text, linkStyle) { blank.onClick() }) { append(blank.text) }
            position = match.range.last + 1
        }
        append(sentence.substring(position))
    }
}
