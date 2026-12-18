package com.valentinschabschneider.rehminder.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.valentinschabschneider.rehminder.Preferences
import com.valentinschabschneider.rehminder.calendar.CalendarInfo
import com.valentinschabschneider.rehminder.calendar.Calendars
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.calendar_switches
import rehminder.shared.generated.resources.calendar_switches_hint

/** Which calendars the New reminder screen offers events from. Only shown once reading the calendar is allowed. */
@Composable
internal fun CalendarSwitches(calendars: Calendars, preferences: Preferences) {
    var all by remember { mutableStateOf(emptyList<CalendarInfo>()) }
    var hidden by remember { mutableStateOf(preferences.hiddenCalendars) }
    LaunchedEffect(Unit) { all = calendars.calendars() }
    if (all.isEmpty()) return

    Column(Modifier.padding(top = 8.dp)) {
        Text(
            stringResource(Res.string.calendar_switches),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(Res.string.calendar_switches_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (calendar in all) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(calendar.name, style = MaterialTheme.typography.bodyLarge)
                    if (calendar.account.isNotEmpty() && calendar.account != calendar.name) {
                        Text(
                            calendar.account,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = calendar.id !in hidden,
                    onCheckedChange = { shown ->
                        hidden = if (shown) hidden - calendar.id else hidden + calendar.id
                        preferences.hiddenCalendars = hidden
                    },
                )
            }
        }
    }
}
