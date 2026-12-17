package com.valentinschabschneider.rehminder.parse

import androidx.compose.runtime.Composable

/** Not built yet on iOS; typing still works. */
@Composable
actual fun rememberSpeechInput(
    onPartial: (String) -> Unit,
    onText: (String) -> Unit,
    onUnavailable: () -> Unit,
): SpeechInput? = null
