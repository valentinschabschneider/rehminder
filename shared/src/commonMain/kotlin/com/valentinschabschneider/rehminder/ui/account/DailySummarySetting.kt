package com.valentinschabschneider.rehminder.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.valentinschabschneider.rehminder.DailySummarySettings
import com.valentinschabschneider.rehminder.DevicePermissions
import com.valentinschabschneider.rehminder.ui.LocalDevice
import kotlin.time.Clock
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.cancel
import rehminder.shared.generated.resources.daily_summary_at
import rehminder.shared.generated.resources.daily_summary_explained
import rehminder.shared.generated.resources.daily_summary_setting
import rehminder.shared.generated.resources.ok

/** The switch for the daily summary, and its time once it is on. */
@Composable
internal fun DailySummarySetting(settings: DailySummarySettings, permissions: DevicePermissions) {
    val state by settings.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }

    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(state.enabled, role = Role.Switch, onValueChange = { on ->
                if (on && !permissions.notifications) permissions.requestNotifications()
                settings.set(enabled = on)
            }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(Res.string.daily_summary_setting), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.daily_summary_explained),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Switch(state.enabled, onCheckedChange = null)
    }
    if (state.enabled) {
        TextButton(onClick = { picking = true }) {
            Text(stringResource(Res.string.daily_summary_at, formatTime(state.time)))
        }
    }
    if (picking) {
        TimeDialog(state.time, onSelect = { settings.set(time = it); picking = false }, onClose = { picking = false })
    }
}

@Composable
private fun formatTime(time: LocalTime): String {
    val zone = TimeZone.currentSystemDefault()
    val today = Clock.System.now().toLocalDateTime(zone).date
    return LocalDevice.current.formatTime(today.atTime(time).toInstant(zone))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: LocalTime, onSelect: (LocalTime) -> Unit, onClose: () -> Unit) {
    val time = rememberTimePickerState(initial.hour, initial.minute)
    AlertDialog(
        onDismissRequest = onClose,
        text = { TimePicker(time) },
        confirmButton = {
            TextButton(onClick = { onSelect(LocalTime(time.hour, time.minute)) }) { Text(stringResource(Res.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(Res.string.cancel)) } },
    )
}
