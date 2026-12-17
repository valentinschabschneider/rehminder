package com.valentinschabschneider.rehminder.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.valentinschabschneider.rehminder.DevicePermissions
import com.valentinschabschneider.rehminder.domain.DeadlineAction
import com.valentinschabschneider.rehminder.domain.Reminder
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.permission_allow
import rehminder.shared.generated.resources.permission_background_location
import rehminder.shared.generated.resources.permission_location
import rehminder.shared.generated.resources.permission_location_off
import rehminder.shared.generated.resources.permission_notifications
import rehminder.shared.generated.resources.permission_ring
import rehminder.shared.generated.resources.permission_settings
import rehminder.shared.generated.resources.permission_turn_on

/** Asks for one missing permission at a time, and only when a reminder needs it. */
@Composable
internal fun PermissionHint(reminders: List<Reminder>, permissions: DevicePermissions) {
    val needsPlace = reminders.any { it.place != null && it.alerts.startedAt == null }
    val alerts = needsPlace || reminders.any { it.notBefore != null || it.deadline != null }
    val rings = reminders.any { it.deadline != null && it.deadlineAction == DeadlineAction.Ring }
    when {
        alerts && !permissions.notifications ->
            Hint(Res.string.permission_notifications, Res.string.permission_allow, permissions::requestNotifications)
        needsPlace && !permissions.location ->
            Hint(Res.string.permission_location, Res.string.permission_allow) { permissions.requestLocation() }
        needsPlace && !permissions.backgroundLocation -> Hint(
            Res.string.permission_background_location,
            Res.string.permission_settings,
            permissions::requestBackgroundLocation,
        )
        needsPlace && !permissions.locationTurnedOn ->
            Hint(Res.string.permission_location_off, Res.string.permission_turn_on, permissions::turnOnLocation)
        rings && !permissions.ringOverLockScreen ->
            Hint(Res.string.permission_ring, Res.string.permission_settings, permissions::requestRingOverLockScreen)
    }
}

@Composable
private fun Hint(text: StringResource, action: StringResource, onClick: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(bottom = 16.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(text))
            Button(
                onClick = onClick,
                modifier = Modifier.padding(top = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                ),
            ) { Text(stringResource(action)) }
        }
    }
}
