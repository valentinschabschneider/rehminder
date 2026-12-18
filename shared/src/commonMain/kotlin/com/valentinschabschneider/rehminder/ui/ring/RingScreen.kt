package com.valentinschabschneider.rehminder.ui.ring

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.valentinschabschneider.rehminder.Device
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.ui.Fawn
import com.valentinschabschneider.rehminder.ui.FawnSpot
import com.valentinschabschneider.rehminder.ui.LocalDevice
import com.valentinschabschneider.rehminder.ui.NotesText
import com.valentinschabschneider.rehminder.ui.OpenMapButton
import com.valentinschabschneider.rehminder.ui.RehminderTheme
import com.valentinschabschneider.rehminder.ui.rememberNow
import com.valentinschabschneider.rehminder.ui.rides
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.alert_deadline
import rehminder.shared.generated.resources.alert_leave
import rehminder.shared.generated.resources.alert_leave_ride
import rehminder.shared.generated.resources.done
import rehminder.shared.generated.resources.open_reminder
import rehminder.shared.generated.resources.ring_again

/** Fills the screen while the phone rings at a deadline. */
@Composable
fun RingScreen(reminder: Reminder, device: Device, onDone: () -> Unit, onAgain: () -> Unit, onOpen: () -> Unit) {
    CompositionLocalProvider(LocalDevice provides device) {
        RehminderTheme {
            Surface(Modifier.fillMaxSize(), color = Fawn, contentColor = Color.White) {
                FawnSpots()
                Column(Modifier.safeDrawingPadding().padding(28.dp)) {
                    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.CenterStart) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(
                                device.formatTime(rememberNow()),
                                style = MaterialTheme.typography.displayLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                reminder.displayTitle,
                                Modifier.padding(top = 24.dp).semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(
                                    when {
                                        reminder.trip?.mode?.rides == true -> Res.string.alert_leave_ride
                                        reminder.trip != null -> Res.string.alert_leave
                                        else -> Res.string.alert_deadline
                                    },
                                ),
                                Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFFF7E2D0),
                            )
                            if (reminder.notes.isNotBlank()) {
                                NotesText(
                                    reminder.notes.trim(),
                                    Modifier.padding(top = 16.dp),
                                    style = MaterialTheme.typography.bodyLarge,
                                    linkColor = Color.White,
                                )
                            }
                            if (reminder.place != null) {
                                OpenMapButton(reminder.place, Modifier.padding(top = 12.dp), Color.White)
                            }
                        }
                    }
                    Button(
                        onClick = onDone,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Fawn),
                    ) { Text(stringResource(Res.string.done), style = MaterialTheme.typography.titleLarge) }
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = onAgain,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    ) { Text(stringResource(Res.string.ring_again), style = MaterialTheme.typography.titleMedium) }
                    TextButton(
                        onClick = onOpen,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 52.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                    ) { Text(stringResource(Res.string.open_reminder), style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

/** The spotted back of a fawn, because "Reh" is German for roe deer. */
@Composable
private fun FawnSpots() = Canvas(Modifier.fillMaxSize()) {
    val scale = size.width / 390f
    SPOTS.forEach { (x, y, radius) ->
        drawOval(
            FawnSpot,
            topLeft = Offset((x - radius) * scale, (y - radius * 0.8f) * scale),
            size = Size(2 * radius * scale, 1.6f * radius * scale),
        )
    }
}

/** Center and radius of each spot, for a screen that is 390 wide. */
private val SPOTS = listOf(
    Triple(40f, 70f, 13f),
    Triple(96f, 40f, 8f),
    Triple(150f, 88f, 16f),
    Triple(226f, 46f, 10f),
    Triple(286f, 92f, 14f),
    Triple(348f, 50f, 9f),
    Triple(24f, 150f, 8f),
    Triple(92f, 164f, 12f),
    Triple(196f, 158f, 8f),
    Triple(252f, 176f, 11f),
    Triple(330f, 160f, 15f),
)
