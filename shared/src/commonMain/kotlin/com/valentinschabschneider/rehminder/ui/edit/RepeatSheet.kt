package com.valentinschabschneider.rehminder.ui.edit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import com.valentinschabschneider.rehminder.domain.Frequency
import com.valentinschabschneider.rehminder.domain.Repeat
import com.valentinschabschneider.rehminder.ui.WORKDAYS
import com.valentinschabschneider.rehminder.ui.repeatText
import com.valentinschabschneider.rehminder.ui.weekdayName
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.repeat_days
import rehminder.shared.generated.resources.repeat_title

/** Chooses how a reminder comes back. [date] is the day of its time, which a weekly repeat keeps. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RepeatSheet(selected: Repeat?, date: LocalDate, onSelect: (Repeat?) -> Unit, onClose: () -> Unit) {
    val select = { repeat: Repeat? ->
        onSelect(repeat)
        onClose()
    }
    val choices = listOf(
        null,
        Repeat(Frequency.Daily),
        Repeat(Frequency.Weekly, WORKDAYS),
        Repeat(Frequency.Weekly),
        Repeat(Frequency.Monthly),
        Repeat(Frequency.Yearly),
    )
    val custom = selected != null && selected !in choices
    var days by remember { mutableStateOf(if (custom) selected.weekdays else setOf(date.dayOfWeek)) }
    var choosingDays by remember { mutableStateOf(custom) }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                stringResource(Res.string.repeat_title),
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            choices.forEach { repeat ->
                val text = repeatText(repeat, date).replaceFirstChar { it.uppercase() }
                Option(text, !choosingDays && repeat == selected) { select(repeat) }
            }
            Option(stringResource(Res.string.repeat_days), choosingDays) { choosingDays = true }
            if (choosingDays) {
                FlowRow(
                    Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DayOfWeek.entries.forEach { day ->
                        FilterChip(
                            selected = day in days,
                            onClick = {
                                days = if (day in days) days - day else days + day
                                if (days.isNotEmpty()) onSelect(Repeat(Frequency.Weekly, days))
                            },
                            label = { Text(weekdayName(day, short = true)) },
                        )
                    }
                }
            }
        }
    }
}
