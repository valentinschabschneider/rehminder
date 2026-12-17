package com.valentinschabschneider.rehminder.parse

import androidx.compose.runtime.Composable

/** The phone's own speech-to-text. */
interface SpeechInput {
    /** True while the microphone is open. */
    val isListening: Boolean

    /** Starts listening, after asking for the microphone if needed. */
    fun start()

    /** Stops listening early; what was said so far is still used. */
    fun stop()
}

/**
 * [onPartial] gets the words while they are spoken, [onText] the final sentence. [onUnavailable] is called
 * when the phone can't turn speech into text. Null where speech input isn't built yet.
 */
@Composable
expect fun rememberSpeechInput(
    onPartial: (String) -> Unit,
    onText: (String) -> Unit,
    onUnavailable: () -> Unit,
): SpeechInput?
