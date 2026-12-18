package com.valentinschabschneider.rehminder.ui.edit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.valentinschabschneider.rehminder.ui.momentText
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.cancel
import rehminder.shared.generated.resources.next
import rehminder.shared.generated.resources.ok
import rehminder.shared.generated.resources.time_deadline_none
import rehminder.shared.generated.resources.time_deadline_title
import rehminder.shared.generated.resources.time_pick
import rehminder.shared.generated.resources.time_start_none
import rehminder.shared.generated.resources.time_start_title
import rehminder.shared.generated.resources.time_arrive_title
import rehminder.shared.generated.resources.trip_remove

internal enum class TimeKind(
    val title: StringResource,
    val none: StringResource,
    /** Offered for today and tomorrow, so that the usual case needs only one tap. */
    val suggestions: List<LocalTime>,
) {
    Start(Res.string.time_start_title, Res.string.time_start_none, listOf(LocalTime(9, 0), LocalTime(19, 0))),
    Deadline(Res.string.time_deadline_title, Res.string.time_deadline_none, listOf(LocalTime(18, 0), LocalTime(23, 0))),
    Arrive(Res.string.time_arrive_title, Res.string.trip_remove, listOf(LocalTime(8, 0), LocalTime(9, 0))),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeSheet(
    now: Instant,
    kind: TimeKind,
    selected: Instant?,
    onSelect: (Instant?) -> Unit,
    onClose: () -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    val select = { time: Instant? ->
        onSelect(time)
        onClose()
    }
    if (picking) {
        DateTimePicker(initial = selected ?: now, onSelect = select, onClose = onClose)
        return
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                stringResource(kind.title),
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Option(stringResource(kind.none), selected == null) { select(null) }
            val suggestions = suggestions(now, kind.suggestions)
            suggestions.forEach { time ->
                Option(momentText(time, now).replaceFirstChar { it.uppercase() }, selected == time) { select(time) }
            }
            val custom = selected != null && selected !in suggestions
            val detail = if (custom) momentText(selected, now).replaceFirstChar { it.uppercase() } else null
            Option(stringResource(Res.string.time_pick), custom, detail) { picking = true }
        }
    }
}

internal fun suggestions(now: Instant, times: List<LocalTime>): List<Instant> {
    val zone = TimeZone.currentSystemDefault()
    val today = now.toLocalDateTime(zone).date
    return listOf(today, today.plus(1, DateTimeUnit.DAY))
        .flatMap { day -> times.map { day.atTime(it).toInstant(zone) } }
        .filter { it > now }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateTimePicker(initial: Instant, onSelect: (Instant) -> Unit, onClose: () -> Unit) {
    val zone = TimeZone.currentSystemDefault()
    val start = remember { initial.toLocalDateTime(zone) }
    var pickingTime by remember { mutableStateOf(false) }
    // The date picker works with midnight in UTC, whatever the phone's time zone is.
    val date = rememberDatePickerState(start.date.toEpochDays() * 1.days.inWholeMilliseconds)
    val time = rememberTimePickerState(start.hour, start.minute)

    if (!pickingTime) {
        DatePickerDialog(
            onDismissRequest = onClose,
            confirmButton = {
                TextButton(onClick = { pickingTime = true }, enabled = date.selectedDateMillis != null) {
                    Text(stringResource(Res.string.next))
                }
            },
            dismissButton = { TextButton(onClick = onClose) { Text(stringResource(Res.string.cancel)) } },
        ) { DatePicker(date) }
    } else {
        AlertDialog(
            onDismissRequest = onClose,
            text = { TimePicker(time) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val day = LocalDate.fromEpochDays(date.selectedDateMillis!! / 1.days.inWholeMilliseconds)
                        onSelect(day.atTime(time.hour, time.minute).toInstant(zone))
                    },
                ) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = { TextButton(onClick = onClose) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}
