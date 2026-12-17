package com.valentinschabschneider.rehminder.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.valentinschabschneider.rehminder.domain.Place
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.map_missing
import rehminder.shared.generated.resources.map_open

/** The current time, updated every few seconds. */
@Composable
internal fun rememberNow(): Instant {
    var now by remember { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5.seconds)
            now = Clock.System.now()
        }
    }
    return now
}

/** Opens the place in the phone's own map app, where the user can start navigation. */
@Composable
internal fun OpenMapButton(
    place: Place,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val uriHandler = LocalUriHandler.current
    val uri = LocalDevice.current.mapUri(place)
    var failed by remember { mutableStateOf(false) }
    TextButton(
        onClick = { failed = runCatching { uriHandler.openUri(uri) }.isFailure },
        modifier = modifier,
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        contentPadding = PaddingValues(vertical = 8.dp),
    ) {
        Icon(AppIcons.Map, contentDescription = null, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(if (failed) stringResource(Res.string.map_missing) else stringResource(Res.string.map_open, place.name))
    }
}
