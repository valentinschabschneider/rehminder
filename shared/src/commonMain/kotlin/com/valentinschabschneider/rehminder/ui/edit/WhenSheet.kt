package com.valentinschabschneider.rehminder.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.valentinschabschneider.rehminder.domain.DeadlineAction
import com.valentinschabschneider.rehminder.domain.Frequency
import com.valentinschabschneider.rehminder.domain.Nag
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.Repeat
import com.valentinschabschneider.rehminder.ui.WORKDAYS
import com.valentinschabschneider.rehminder.ui.momentText
import com.valentinschabschneider.rehminder.ui.startText
import com.valentinschabschneider.rehminder.ui.repeatDate
import com.valentinschabschneider.rehminder.ui.repeatText
import com.valentinschabschneider.rehminder.ui.weekdayName
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.nag_chip_gently
import rehminder.shared.generated.resources.nag_chip_hard
import rehminder.shared.generated.resources.nag_chip_off
import rehminder.shared.generated.resources.ok
import rehminder.shared.generated.resources.repeat_days
import rehminder.shared.generated.resources.repeat_title
import rehminder.shared.generated.resources.time_deadline_none
import rehminder.shared.generated.resources.time_deadline_title
import rehminder.shared.generated.resources.time_start_none
import rehminder.shared.generated.resources.time_start_title
import rehminder.shared.generated.resources.when_action
import rehminder.shared.generated.resources.when_nag
import rehminder.shared.generated.resources.when_notify
import rehminder.shared.generated.resources.when_pick
import rehminder.shared.generated.resources.when_ring
import rehminder.shared.generated.resources.when_title

private enum class Picking { Start, Deadline }

private val NAGS = listOf(Nag.Off to Res.string.nag_chip_off, Nag.Gently to Res.string.nag_chip_gently, Nag.Hard to Res.string.nag_chip_hard)

/**
 * Everything about when: from when, until when, what happens at the deadline, how often until then, and repeats.
 * Each tap changes the draft right away, so the sentence behind the sheet always shows the result.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun WhenSheet(
    draft: Reminder,
    now: Instant,
    onChange: ((Reminder) -> Reminder) -> Unit,
    onClose: () -> Unit,
) {
    var picking by remember { mutableStateOf<Picking?>(null) }

    when (picking) {
        Picking.Start -> return DateTimePicker(
            initial = draft.notBefore ?: now,
            onSelect = { time ->
                onChange { it.copy(notBefore = time) }
                picking = null
            },
            onClose = { picking = null },
        )
        Picking.Deadline -> return DateTimePicker(
            initial = draft.deadline ?: draft.notBefore ?: now,
            onSelect = { time ->
                onChange { it.copy(deadline = time, occasion = null) }
                picking = null
            },
            onClose = { picking = null },
        )
        null -> Unit
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(true)) {
        val scroll = rememberScrollState()
        // Only the choices scroll, so OK is always in reach.
        Column(Modifier.navigationBarsPadding()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(horizontal = 24.dp)
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(Res.string.when_title),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )

                // "Be there by" has its own time, so only the repeat is left to choose.
                if (draft.trip == null) {
                    Section(Res.string.time_start_title)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(stringResource(Res.string.time_start_none), draft.notBefore == null) {
                            onChange { it.copy(notBefore = null) }
                        }
                        val starts = suggestions(now, TimeKind.Start.suggestions)
                        starts.forEach { time ->
                            Chip(momentText(time, now, short = true).capitalized(), draft.notBefore == time) {
                                onChange { it.copy(notBefore = time) }
                            }
                        }
                        val start = draft.notBefore
                        val custom = start != null && start !in starts
                        val label = if (custom) startText(start, now, short = true) else stringResource(Res.string.when_pick)
                        Chip(label.capitalized(), custom) { picking = Picking.Start }
                    }

                    Section(Res.string.time_deadline_title)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(stringResource(Res.string.time_deadline_none), draft.deadline == null) {
                            onChange { it.copy(deadline = null, occasion = null) }
                        }
                        val deadlines = suggestions(now, TimeKind.Deadline.suggestions)
                        deadlines.forEach { time ->
                            Chip(momentText(time, now, short = true).capitalized(), draft.deadline == time) {
                                onChange { it.copy(deadline = time, occasion = null) }
                            }
                        }
                        val deadline = draft.deadline
                        val custom = deadline != null && deadline !in deadlines
                        val label = if (custom) momentText(deadline, now, short = true) else stringResource(Res.string.when_pick)
                        Chip(label.capitalized(), custom) { picking = Picking.Deadline }
                    }
                }

                if (draft.deadline != null) {
                    Section(Res.string.when_action)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(stringResource(Res.string.when_ring), draft.deadlineAction == DeadlineAction.Ring) {
                            onChange { it.copy(deadlineAction = DeadlineAction.Ring) }
                        }
                        Chip(stringResource(Res.string.when_notify), draft.deadlineAction == DeadlineAction.Notify) {
                            onChange { it.copy(deadlineAction = DeadlineAction.Notify) }
                        }
                    }
                    Section(Res.string.when_nag)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NAGS.forEach { (nag, text) ->
                            Chip(stringResource(text), draft.nag == nag) { onChange { it.copy(nag = nag) } }
                        }
                    }
                }

                // A repeat counts on from a time, so it waits until there is one.
                val date = draft.repeatDate()
                if (date != null) {
                    Section(Res.string.repeat_title)
                    val choices = listOf(
                        null,
                        Repeat(Frequency.Daily),
                        Repeat(Frequency.Weekly, WORKDAYS),
                        Repeat(Frequency.Weekly),
                        Repeat(Frequency.Monthly),
                        Repeat(Frequency.Yearly),
                    )
                    // The choices don't know the remembered day of the month. Saving takes care of it.
                    val selected = draft.repeat?.copy(dayOfMonth = null)
                    var choosingDays by remember { mutableStateOf(selected != null && selected !in choices) }
                    var days by remember {
                        mutableStateOf(if (choosingDays) selected!!.weekdays else setOf(date.dayOfWeek))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        choices.forEach { repeat ->
                            Chip(repeatText(repeat, date).capitalized(), !choosingDays && repeat == selected) {
                                choosingDays = false
                                onChange { it.copy(repeat = repeat) }
                            }
                        }
                        Chip(stringResource(Res.string.repeat_days), choosingDays) {
                            choosingDays = true
                            onChange { it.copy(repeat = Repeat(Frequency.Weekly, days)) }
                        }
                    }
                    if (choosingDays) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DayOfWeek.entries.forEach { day ->
                                Chip(weekdayName(day, short = true), day in days) {
                                    val next = if (day in days) days - day else days + day
                                    if (next.isNotEmpty()) {
                                        days = next
                                        onChange { it.copy(repeat = Repeat(Frequency.Weekly, next)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Shows that there is more below.
            if (scroll.canScrollForward) HorizontalDivider()
            Button(onClick = onClose, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp).heightIn(min = 52.dp)) {
                Text(stringResource(Res.string.ok))
            }
        }
    }
}

@Composable
private fun Section(text: StringResource) = Text(
    stringResource(text),
    Modifier.padding(top = 12.dp).semantics { heading() },
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
internal fun Chip(text: String, selected: Boolean, onClick: () -> Unit) =
    FilterChip(selected, onClick = onClick, label = { Text(text) })

private fun String.capitalized() = replaceFirstChar { it.uppercase() }
