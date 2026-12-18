package com.valentinschabschneider.rehminder.ui.tutorial

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.valentinschabschneider.rehminder.ui.AppIcons
import com.valentinschabschneider.rehminder.ui.Fawn
import com.valentinschabschneider.rehminder.ui.FawnSpot
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.account_intro
import rehminder.shared.generated.resources.account_sign_in
import rehminder.shared.generated.resources.tutorial_sign_in_title
import rehminder.shared.generated.resources.tutorial_continue
import rehminder.shared.generated.resources.tutorial_got_it
import rehminder.shared.generated.resources.tutorial_idea_place
import rehminder.shared.generated.resources.tutorial_idea_place_text
import rehminder.shared.generated.resources.tutorial_idea_ring
import rehminder.shared.generated.resources.tutorial_idea_ring_text
import rehminder.shared.generated.resources.tutorial_idea_trip
import rehminder.shared.generated.resources.tutorial_idea_trip_text
import rehminder.shared.generated.resources.tutorial_not_now
import rehminder.shared.generated.resources.tutorial_skip
import rehminder.shared.generated.resources.tutorial_start
import rehminder.shared.generated.resources.tutorial_step
import rehminder.shared.generated.resources.tutorial_welcome_text
import rehminder.shared.generated.resources.tutorial_welcome_title

/** The parts of the example reminder that the tutorial explains, in order. */
enum class TutorialStep { Title, Place, When, Deadline, Save }

/** The first screen on a new phone: what Rehminder is for, before trying it with an example. */
@Composable
fun WelcomeScreen(onStart: () -> Unit, onSkip: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
            TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.End).padding(top = 8.dp)) {
                Text(stringResource(Res.string.tutorial_skip))
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DeerSpots(160.dp)
                Text(
                    stringResource(Res.string.tutorial_welcome_title),
                    Modifier.padding(top = 32.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(Res.string.tutorial_welcome_text),
                    Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Column(Modifier.padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Idea(AppIcons.Pin, Res.string.tutorial_idea_place, Res.string.tutorial_idea_place_text)
                    Idea(AppIcons.Clock, Res.string.tutorial_idea_trip, Res.string.tutorial_idea_trip_text)
                    Idea(AppIcons.Bell, Res.string.tutorial_idea_ring, Res.string.tutorial_idea_ring_text, ring = true)
                }
            }
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).heightIn(min = 60.dp),
            ) { Text(stringResource(Res.string.tutorial_start), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** The fawn's coat from the ring screen, as a small picture of the deer in the name. */
@Composable
private fun DeerSpots(size: Dp) {
    Box(Modifier.size(size).background(Fawn, CircleShape)) {
        listOf(
            Triple(0.12f, 0.34f, 0.1f),
            Triple(0.76f, 0.24f, 0.07f),
            Triple(0.78f, 0.6f, 0.09f),
            Triple(0.2f, 0.66f, 0.06f),
            Triple(0.52f, 0.84f, 0.05f),
        ).forEach { (x, y, s) ->
            Box(Modifier.offset(size * x, size * y).size(size * s).background(FawnSpot, CircleShape))
        }
        Icon(
            AppIcons.Logo,
            null,
            Modifier.align(Alignment.Center).size(size * 0.55f),
            tint = MaterialTheme.colorScheme.tertiaryContainer,
        )
    }
}

@Composable
private fun Idea(icon: ImageVector, title: StringResource, text: StringResource, ring: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (ring) colors.tertiaryContainer else colors.surfaceContainerLow,
        contentColor = if (ring) colors.onTertiaryContainer else colors.onSurface,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).background(if (ring) colors.tertiary else colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = if (ring) colors.onTertiary else colors.primary)
            }
            Column(Modifier.padding(start = 16.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (ring) colors.onTertiaryContainer else colors.onSurfaceVariant,
                )
            }
        }
    }
}

/** Explains one part of the example reminder, right below it. */
@Composable
internal fun CoachBubble(step: TutorialStep, text: String, onNext: (() -> Unit)?, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        // Dark forest green in the light theme, and the other way round in the dark one.
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        contentColor = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = if (onNext == null) 16.dp else 4.dp)) {
            Text(
                stringResource(Res.string.tutorial_step, step.ordinal + 1, TutorialStep.entries.size),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(text, Modifier.padding(top = 4.dp, end = 8.dp), style = MaterialTheme.typography.bodyLarge)
            if (onNext != null) {
                TextButton(onClick = onNext, modifier = Modifier.align(Alignment.End)) {
                    Text(
                        stringResource(Res.string.tutorial_got_it),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** Says why a permission is needed, right before Android asks for it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PermissionExplainer(
    icon: ImageVector,
    title: StringResource,
    text: StringResource,
    steps: StringResource?,
    onContinue: () -> Unit,
    onNotNow: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onNotNow, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            Box(
                Modifier.size(56.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
            Text(
                stringResource(title),
                Modifier.padding(top = 16.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(text),
                Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (steps != null) {
                Surface(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) { Text(stringResource(steps), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
            }
            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 52.dp),
                shape = RoundedCornerShape(20.dp),
            ) { Text(stringResource(Res.string.tutorial_continue), style = MaterialTheme.typography.titleMedium) }
            TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(stringResource(Res.string.tutorial_not_now))
            }
            Spacer(Modifier.size(8.dp))
        }
    }
}

/** After the first reminder: syncing is optional, so "Not now" is just as easy. */
@Composable
fun SignInOffer(onSignIn: () -> Unit, onNotNow: () -> Unit) = AlertDialog(
    onDismissRequest = onNotNow,
    title = { Text(stringResource(Res.string.tutorial_sign_in_title)) },
    text = { Text(stringResource(Res.string.account_intro)) },
    confirmButton = { TextButton(onClick = onSignIn) { Text(stringResource(Res.string.account_sign_in)) } },
    dismissButton = { TextButton(onClick = onNotNow) { Text(stringResource(Res.string.tutorial_not_now)) } },
)
