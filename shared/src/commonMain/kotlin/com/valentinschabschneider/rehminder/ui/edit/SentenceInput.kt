package com.valentinschabschneider.rehminder.ui.edit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.valentinschabschneider.rehminder.parse.MAX_SENTENCE_LENGTH
import com.valentinschabschneider.rehminder.parse.rememberSpeechInput
import com.valentinschabschneider.rehminder.ui.AppIcons
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.understand_failed
import rehminder.shared.generated.resources.understand_go
import rehminder.shared.generated.resources.understand_hint
import rehminder.shared.generated.resources.understand_no_speech
import rehminder.shared.generated.resources.understand_nothing
import rehminder.shared.generated.resources.understand_sign_in
import rehminder.shared.generated.resources.understand_listening
import rehminder.shared.generated.resources.understand_speak
import rehminder.shared.generated.resources.understand_stop

/** "Say or type it": a sentence that fills in the form below. Only for signed-in users. */
@Composable
internal fun SentenceInput(viewModel: EditViewModel, modifier: Modifier = Modifier) {
    val canUnderstand by viewModel.canUnderstand.collectAsStateWithLifecycle(false)
    val understanding by viewModel.understanding.collectAsStateWithLifecycle()
    var sentence by rememberSaveable { mutableStateOf("") }
    var noSpeech by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val language = Locale.current.language

    if (!canUnderstand) {
        Text(
            stringResource(Res.string.understand_sign_in),
            modifier,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    fun go(text: String) {
        focusManager.clearFocus()
        viewModel.understand(text, language)
    }

    val speech = rememberSpeechInput(
        onPartial = { heard -> sentence = heard.take(MAX_SENTENCE_LENGTH) },
        onText = { said ->
            sentence = said.take(MAX_SENTENCE_LENGTH)
            noSpeech = false
            go(sentence)
        },
        onUnavailable = { noSpeech = true },
    )
    val listening = speech?.isListening == true
    val busy = understanding == Understanding.Busy

    Column(modifier) {
        OutlinedTextField(
            value = sentence,
            onValueChange = { sentence = it.take(MAX_SENTENCE_LENGTH) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && !listening,
            placeholder = {
                Text(stringResource(if (listening) Res.string.understand_listening else Res.string.understand_hint))
            },
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { go(sentence) }),
            shape = MaterialTheme.shapes.large,
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when {
                        busy -> CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                        listening -> IconButton(onClick = { speech?.stop() }) {
                            Icon(
                                AppIcons.Mic,
                                stringResource(Res.string.understand_stop),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                        sentence.isNotBlank() -> IconButton(onClick = { go(sentence) }) {
                            Icon(AppIcons.Send, stringResource(Res.string.understand_go))
                        }
                        speech != null -> IconButton(onClick = { noSpeech = false; speech.start() }) {
                            Icon(AppIcons.Mic, stringResource(Res.string.understand_speak))
                        }
                    }
                }
            },
        )
        val message = when {
            understanding == Understanding.Failed -> Res.string.understand_failed
            understanding == Understanding.NothingUnderstood -> Res.string.understand_nothing
            noSpeech -> Res.string.understand_no_speech
            else -> null
        }
        if (message != null) {
            Text(
                stringResource(message),
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,

            )
        }
    }
}
