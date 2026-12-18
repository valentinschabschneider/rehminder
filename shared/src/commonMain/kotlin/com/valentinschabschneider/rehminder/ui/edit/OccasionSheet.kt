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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import com.valentinschabschneider.rehminder.DevicePermissions
import com.valentinschabschneider.rehminder.domain.DueBefore
import com.valentinschabschneider.rehminder.domain.Frequency
import com.valentinschabschneider.rehminder.domain.LeadTime
import com.valentinschabschneider.rehminder.domain.Occasion
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.daysBefore
import com.valentinschabschneider.rehminder.domain.nextDate
import com.valentinschabschneider.rehminder.domain.preparingFor
import com.valentinschabschneider.rehminder.ui.occasionDateText
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.cancel
import rehminder.shared.generated.resources.due_day_before
import rehminder.shared.generated.resources.due_on_the_day
import rehminder.shared.generated.resources.lead_one_month
import rehminder.shared.generated.resources.lead_one_week
import rehminder.shared.generated.resources.lead_two_weeks
import rehminder.shared.generated.resources.ok
import rehminder.shared.generated.resources.occasion_anniversary
import rehminder.shared.generated.resources.occasion_birthday
import rehminder.shared.generated.resources.occasion_birthday_of
import rehminder.shared.generated.resources.occasion_birthday_of_s
import rehminder.shared.generated.resources.occasion_date
import rehminder.shared.generated.resources.occasion_due
import rehminder.shared.generated.resources.occasion_from_contacts
import rehminder.shared.generated.resources.occasion_lead
import rehminder.shared.generated.resources.occasion_name
import rehminder.shared.generated.resources.occasion_once
import rehminder.shared.generated.resources.occasion_other
import rehminder.shared.generated.resources.occasion_pick_date
import rehminder.shared.generated.resources.occasion_present
import rehminder.shared.generated.resources.occasion_remove
import rehminder.shared.generated.resources.occasion_repeat
import rehminder.shared.generated.resources.occasion_title
import rehminder.shared.generated.resources.occasion_yearly
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

private enum class Kind(val label: StringResource) {
    Birthday(Res.string.occasion_birthday),
    Anniversary(Res.string.occasion_anniversary),
    Other(Res.string.occasion_other),
}

private val LEADS = listOf(
    LeadTime.OneWeek to Res.string.lead_one_week,
    LeadTime.TwoWeeks to Res.string.lead_two_weeks,
    LeadTime.OneMonth to Res.string.lead_one_month,
)
private val DUES = listOf(DueBefore.DayBefore to Res.string.due_day_before, DueBefore.OnTheDay to Res.string.due_on_the_day)

/** "Annas Geburtstag", but "Klaus' Geburtstag". */
private suspend fun birthdayOf(name: String): String {
    val first = name.trim().substringBefore(' ')
    val plain = first.last().lowercaseChar() !in setOf('s', 'ß', 'x', 'z')
    return getString(if (plain) Res.string.occasion_birthday_of else Res.string.occasion_birthday_of_s, first)
}

/** Sets the date that [draft] gets ready for, with its start and deadline before it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun OccasionSheet(
    draft: Reminder,
    permissions: DevicePermissions,
    onSelect: (Reminder) -> Unit,
    onClose: () -> Unit,
) {
    val zone = TimeZone.currentSystemDefault()
    val today = Clock.System.now().toLocalDateTime(zone).date
    val existing = draft.occasion
    var kind by remember { mutableStateOf(if (existing == null) Kind.Birthday else Kind.Other) }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var date by remember { mutableStateOf(existing?.date) }
    var person by remember { mutableStateOf<String?>(null) }
    var yearly by remember { mutableStateOf(existing == null || draft.repeat?.frequency == Frequency.Yearly) }
    var lead by remember { mutableStateOf(existing?.leadTime(draft.notBefore, zone) ?: LeadTime.TwoWeeks) }
    var due by remember { mutableStateOf(existing?.dueBefore(draft.deadline, zone) ?: DueBefore.DayBefore) }
    var pickingDate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    if (pickingDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: today).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(),
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        date = Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date
                    }
                    pickingDate = false
                }) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(stringResource(Res.string.cancel)) } },
        ) { DatePicker(state) }
        return
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(Res.string.occasion_title),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedButton(
                onClick = {
                    permissions.pickContact { contact ->
                        if (contact == null) return@pickContact
                        kind = Kind.Birthday
                        person = contact.name.trim().substringBefore(' ')
                        scope.launch { name = birthdayOf(contact.name) }
                        val month = contact.birthdayMonth
                        val day = contact.birthdayDay
                        if (month != null && day != null) date = nextDate(month, day, today)
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(Res.string.occasion_from_contacts)) }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kind.entries.forEach { option ->
                    FilterChip(
                        selected = kind == option,
                        onClick = {
                            kind = option
                            if (option == Kind.Anniversary && name.isBlank()) {
                                scope.launch { name = getString(Res.string.occasion_anniversary) }
                            }
                            yearly = option != Kind.Other
                        },
                        label = { Text(stringResource(option.label)) },
                    )
                }
            }

            OutlinedTextField(
                name,
                onValueChange = { name = it.take(200) },
                label = { Text(stringResource(Res.string.occasion_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = { pickingDate = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(date?.let { "${stringResource(Res.string.occasion_date)}: ${occasionDateText(it)}" }
                    ?: stringResource(Res.string.occasion_pick_date))
            }

            Label(Res.string.occasion_repeat)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!yearly, onClick = { yearly = false }, label = { Text(stringResource(Res.string.occasion_once)) })
                FilterChip(yearly, onClick = { yearly = true }, label = { Text(stringResource(Res.string.occasion_yearly)) })
            }
            Label(Res.string.occasion_lead)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LEADS.forEach { (option, text) ->
                    FilterChip(lead == option, onClick = { lead = option }, label = { Text(stringResource(text)) })
                }
            }
            Label(Res.string.occasion_due)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DUES.forEach { (option, text) ->
                    FilterChip(due == option, onClick = { due = option }, label = { Text(stringResource(text)) })
                }
            }

            val chosen = date
            val presentTitle = person?.let { stringResource(Res.string.occasion_present, it) }
            Button(
                onClick = {
                    if (chosen == null) return@Button
                    val occasion = Occasion(name.trim().ifEmpty { "?" }, chosen)
                    val titled = if (draft.title.isBlank() && presentTitle != null && kind == Kind.Birthday) {
                        draft.copy(title = presentTitle)
                    } else {
                        draft
                    }
                    onSelect(titled.preparingFor(occasion, lead, due, yearly, zone))
                    onClose()
                },
                enabled = chosen != null && name.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(Res.string.ok)) }
            if (existing != null) {
                TextButton(
                    onClick = {
                        onSelect(draft.copy(occasion = null))
                        onClose()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(Res.string.occasion_remove)) }
            }
        }
    }
}

@Composable
private fun Label(text: StringResource) = Text(
    stringResource(text),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

private fun Occasion.leadTime(start: Instant?, zone: TimeZone): LeadTime? {
    val days = start?.let { daysBefore(it, zone) } ?: return null
    return LeadTime.entries.minByOrNull { kotlin.math.abs(it.days - days) }
}

private fun Occasion.dueBefore(deadline: Instant?, zone: TimeZone): DueBefore? {
    val days = deadline?.let { daysBefore(it, zone) } ?: return null
    return DueBefore.entries.find { it.days == days }
}
