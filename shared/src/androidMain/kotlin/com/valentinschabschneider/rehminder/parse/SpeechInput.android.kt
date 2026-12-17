package com.valentinschabschneider.rehminder.parse

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Listens with Android's speech recognition inside the app. The system's speech screen isn't used,
 * because on some phones (without the Google app's voice search) it only says it isn't available.
 * On-device recognition is tried first; if it can't handle the language, the phone's default service is used.
 */
@Composable
actual fun rememberSpeechInput(
    onPartial: (String) -> Unit,
    onText: (String) -> Unit,
    onUnavailable: () -> Unit,
): SpeechInput? {
    val context = LocalContext.current
    val callbacks = Callbacks(
        rememberUpdatedState(onPartial).value,
        rememberUpdatedState(onText).value,
        rememberUpdatedState(onUnavailable).value,
    )
    val input = remember(context) { AndroidSpeechInput(context.applicationContext) }
    input.callbacks = callbacks
    val askForMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) input.listen()
    }
    input.askForMicrophone = { askForMicrophone.launch(Manifest.permission.RECORD_AUDIO) }
    DisposableEffect(input) { onDispose { input.release() } }
    return input
}

private class Callbacks(val onPartial: (String) -> Unit, val onText: (String) -> Unit, val onUnavailable: () -> Unit)

private class AndroidSpeechInput(private val context: Context) : SpeechInput {
    var callbacks: Callbacks? = null
    var askForMicrophone: () -> Unit = {}

    override var isListening by mutableStateOf(false)
        private set

    private var recognizer: SpeechRecognizer? = null
    private var attempts = emptyList<Attempt>()
    private var heardSomething = false
    private var lastPartial = ""

    /** One way to recognize speech: a recognizer and the language to ask it for. */
    private class Attempt(val onDevice: Boolean, val language: String?)

    override fun start() {
        if (isListening) return
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) listen() else askForMicrophone()
    }

    fun listen() {
        // The app language, which may differ from the phone's.
        val language = Locale.getDefault().toLanguageTag()
        attempts = buildList {
            if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) add(Attempt(true, language))
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                add(Attempt(false, language))
                add(Attempt(false, null))
            }
        }
        heardSomething = false
        lastPartial = ""
        next()
    }

    private fun next() {
        release()
        val attempt = attempts.firstOrNull()
        if (attempt == null) {
            isListening = false
            callbacks?.onUnavailable?.invoke()
            return
        }
        attempts = attempts.drop(1)
        val created = try {
            if (attempt.onDevice) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        } catch (_: Exception) {
            null
        }
        if (created == null) return next()
        recognizer = created
        created.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        attempt.language?.let { intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        isListening = true
        created.startListening(intent)
    }

    override fun stop() {
        recognizer?.stopListening()
    }

    fun release() {
        recognizer?.destroy()
        recognizer = null
    }

    private fun finish(text: String) {
        isListening = false
        release()
        if (text.isNotBlank()) callbacks?.onText?.invoke(text.trim())
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() {
            heardSomething = true
        }
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults.firstResult() ?: return
            if (text.isBlank()) return
            heardSomething = true
            lastPartial = text
            callbacks?.onPartial?.invoke(text)
        }

        override fun onResults(results: Bundle?) = finish(results.firstResult()?.ifBlank { null } ?: lastPartial)

        override fun onError(error: Int) {
            when (error) {
                // Nothing (more) was said: keep what was heard so far.
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(lastPartial)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    isListening = false
                    release()
                }
                // This recognizer can't do it, for example not in this language: try the next one.
                else -> if (heardSomething && lastPartial.isNotBlank()) finish(lastPartial) else next()
            }
        }
    }
}

private fun Bundle?.firstResult(): String? =
    this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
