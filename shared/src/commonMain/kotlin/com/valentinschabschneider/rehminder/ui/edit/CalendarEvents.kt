package com.valentinschabschneider.rehminder.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.valentinschabschneider.rehminder.DevicePermissions
import com.valentinschabschneider.rehminder.calendar.CalendarEvent
import com.valentinschabschneider.rehminder.ui.AppIcons
import com.valentinschabschneider.rehminder.ui.LocalDevice
import com.valentinschabschneider.rehminder.ui.momentText
import com.valentinschabschneider.rehminder.ui.rememberNow
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.calendar_all_day
import rehminder.shared.generated.resources.calendar_from
import rehminder.shared.generated.resources.calendar_use

/** "From your calendar": upcoming events that fill in the form when tapped. Asks for the permission first. */
@Composable
internal fun CalendarEvents(viewModel: EditViewModel, permissions: DevicePermissions, modifier: Modifier = Modifier) {
    val events by viewModel.events.collectAsStateWithLifecycle()
    LaunchedEffect(permissions.calendar) { viewModel.loadEvents() }

    if (!permissions.calendar) {
        TextButton(
            onClick = { permissions.requestCalendar { granted -> if (granted) viewModel.loadEvents() } },
            modifier = modifier,
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
        ) {
            Icon(AppIcons.Calendar, null, Modifier.padding(end = 8.dp).size(20.dp))
            Text(stringResource(Res.string.calendar_use))
        }
        return
    }
    if (events.isEmpty()) return

    val now = rememberNow()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(Res.string.calendar_from),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(events, key = { "${it.link.eventId}-${it.link.originalBegin}" }) { event ->
                EventCard(event, now) { viewModel.useEvent(event) }
            }
        }
    }
}

@Composable
private fun EventCard(event: CalendarEvent, now: Instant, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.widthIn(min = 140.dp, max = 220.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                event.title.ifEmpty { event.location.orEmpty() },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val time = if (event.allDay) {
                stringResource(Res.string.calendar_all_day, LocalDevice.current.formatDate(event.begin))
            } else {
                momentText(event.begin, now)
            }
            Text(time, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            event.location?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
