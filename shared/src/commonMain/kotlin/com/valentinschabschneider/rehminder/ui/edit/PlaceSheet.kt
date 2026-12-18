package com.valentinschabschneider.rehminder.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.valentinschabschneider.rehminder.DevicePermissions
import com.valentinschabschneider.rehminder.FoundPlace
import com.valentinschabschneider.rehminder.Suggestion
import com.valentinschabschneider.rehminder.domain.AnyStore
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.StoreType
import com.valentinschabschneider.rehminder.domain.PlaceTrigger
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.parse.PlaceRequest
import com.valentinschabschneider.rehminder.ui.AppIcons
import com.valentinschabschneider.rehminder.ui.storeText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.ok
import rehminder.shared.generated.resources.place_add
import rehminder.shared.generated.resources.place_anywhere
import rehminder.shared.generated.resources.place_arrive
import rehminder.shared.generated.resources.place_delete
import rehminder.shared.generated.resources.place_find
import rehminder.shared.generated.resources.place_found
import rehminder.shared.generated.resources.place_here
import rehminder.shared.generated.resources.place_here_name
import rehminder.shared.generated.resources.place_leave
import rehminder.shared.generated.resources.place_locating
import rehminder.shared.generated.resources.place_name
import rehminder.shared.generated.resources.place_no_location
import rehminder.shared.generated.resources.place_no_permission
import rehminder.shared.generated.resources.place_no_result
import rehminder.shared.generated.resources.place_or
import rehminder.shared.generated.resources.place_save
import rehminder.shared.generated.resources.place_save_for_later
import rehminder.shared.generated.resources.place_search_clear
import rehminder.shared.generated.resources.place_search_failed
import rehminder.shared.generated.resources.place_search_label
import rehminder.shared.generated.resources.place_search_off
import rehminder.shared.generated.resources.place_title
import rehminder.shared.generated.resources.place_trip
import rehminder.shared.generated.resources.place_use
import rehminder.shared.generated.resources.store_option
import rehminder.shared.generated.resources.store_option_detail

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaceSheet(
    viewModel: EditViewModel,
    draft: Reminder,
    permissions: DevicePermissions,
    /** A place named in a spoken or typed sentence, so the search opens with it. */
    request: PlaceRequest? = null,
    onClose: () -> Unit,
) {
    var adding by remember { mutableStateOf(request != null) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(bottom = 16.dp),
        ) {
            if (adding) {
                // The new place is chosen, so there is nothing left to pick. "When I leave" stays one tap away on the form.
                // "Be there by" needs one place to go to.
                AddPlace(viewModel, permissions, request ?: PlaceRequest(), offerStores = draft.trip == null, onAdded = onClose)
            } else {
                ChoosePlace(viewModel, draft, onAdd = { adding = true }, onClose)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoosePlace(viewModel: EditViewModel, draft: Reminder, onAdd: () -> Unit, onClose: () -> Unit) {
    val places by viewModel.places.collectAsStateWithLifecycle()
    val used by viewModel.usedPlaceIds.collectAsStateWithLifecycle()
    // One-time places aren't in the saved list, but this reminder's stays selectable.
    val oneTime = listOfNotNull(viewModel.original?.place, draft.place).filter { !it.isSaved }.distinctBy { it.id }
    Title(Res.string.place_title)
    // "Be there by" always needs a place to go to.
    if (draft.trip == null) {
        Option(stringResource(Res.string.place_anywhere), !draft.hasPlace) {
            viewModel.change { it.copy(place = null, anyStore = null) }
            onClose()
        }
        // Like a one-time place, a store rule is only offered while this reminder uses it.
        listOfNotNull(viewModel.original?.anyStore, draft.anyStore).distinct().forEach { store ->
            StoreOption(store, selected = draft.anyStore == store) {
                viewModel.useAnyStore(store)
                onClose()
            }
        }
    }
    oneTime.forEach { place ->
        Option(place.name, draft.place?.id == place.id, detail = place.address) {
            viewModel.change { it.copy(place = place, anyStore = null) }
        }
    }
    places.forEach { place ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Option(place.name, draft.place?.id == place.id, detail = place.address, modifier = Modifier.weight(1f)) {
                viewModel.change { it.copy(place = place, anyStore = null) }
            }
            if (place.id !in used) {
                IconButton(onClick = { viewModel.deletePlace(place) }, Modifier.padding(end = 12.dp)) {
                    Icon(AppIcons.Delete, stringResource(Res.string.place_delete, place.name), Modifier.size(22.dp))
                }
            }
        }
    }
    TextButton(onClick = onAdd, Modifier.padding(horizontal = 12.dp)) {
        Icon(AppIcons.Search, contentDescription = null, Modifier.size(22.dp))
        Text(stringResource(Res.string.place_add), Modifier.padding(start = 10.dp))
    }
    // With one place picked, the reminder comes on arriving, on leaving, or in time to be there by a time.
    if (draft.place != null) {
        FlowRow(
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PlaceTrigger.entries.forEach { trigger ->
                val text = if (trigger == PlaceTrigger.Arrive) Res.string.place_arrive else Res.string.place_leave
                Chip(stringResource(text), draft.trip == null && draft.placeTrigger == trigger) {
                    viewModel.change { it.copy(trip = null, placeTrigger = trigger) }
                }
            }
            Chip(stringResource(Res.string.place_trip), draft.trip != null) {
                if (draft.trip == null) viewModel.setTrip(true)
            }
        }
        Button(onClick = onClose, Modifier.fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 52.dp)) {
            Text(stringResource(Res.string.ok))
        }
    }
}

/** What the user picked: a search result, or where they are, which has no [FoundPlace]. */
private class Picked(val name: String, val location: GeoPoint, val found: FoundPlace?)

@Composable
private fun AddPlace(
    viewModel: EditViewModel,
    permissions: DevicePermissions,
    request: PlaceRequest,
    offerStores: Boolean,
    onAdded: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf(viewModel.newSearchSession()) }
    var near by remember { mutableStateOf<GeoPoint?>(null) }
    var query by remember { mutableStateOf(request.query) }
    var suggestions by remember { mutableStateOf(emptyList<Suggestion>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<StringResource?>(null) }
    var picked by remember { mutableStateOf<Picked?>(null) }
    // A personal place such as home, named in a sentence, is meant to be saved under that name.
    var save by remember { mutableStateOf(request.name != null) }
    var name by remember { mutableStateOf("") }
    val hereName = stringResource(Res.string.place_here_name)

    LaunchedEffect(Unit) { near = viewModel.roughLocation() }
    LaunchedEffect(query) {
        if (query.isBlank() || !viewModel.canSearch) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        // Waits until the user stops typing for a moment.
        delay(300)
        val found = session.suggest(query.trim(), near)
        message = when {
            found == null -> Res.string.place_search_failed
            found.isEmpty() -> Res.string.place_no_result
            else -> null
        }
        suggestions = found.orEmpty()
    }

    fun pick(place: Picked?) {
        picked = place
        name = request.name ?: if (place?.found != null) place.name else ""
    }

    fun locate(allowed: Boolean) {
        if (!allowed) {
            message = Res.string.place_no_permission
            return
        }
        scope.launch {
            busy = true
            message = Res.string.place_locating
            val location = viewModel.currentLocation()
            busy = false
            message = if (location == null) Res.string.place_no_location else Res.string.place_found
            query = ""
            pick(location?.let { Picked(hereName, it, found = null) })
        }
    }

    fun choose(suggestion: Suggestion) = scope.launch {
        busy = true
        val found = session.choose(suggestion)
        busy = false
        // The chosen result ends the session. Searching again starts a new one.
        session = viewModel.newSearchSession()
        message = if (found == null) Res.string.place_search_failed else null
        pick(found?.let { Picked(it.name ?: suggestion.name, it.location, it) })
    }

    Title(Res.string.place_find)
    Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            onClick = { if (permissions.location) locate(true) else permissions.requestLocation(::locate) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Icon(AppIcons.Pin, contentDescription = null, Modifier.size(22.dp))
            Text(stringResource(Res.string.place_here), Modifier.padding(start = 10.dp))
        }
        Text(stringResource(Res.string.place_or), color = MaterialTheme.colorScheme.onSurfaceVariant)
        SheetField(
            value = query,
            onValueChange = {
                query = it
                message = null
                pick(null)
            },
            placeholder = stringResource(Res.string.place_search_label),
            enabled = viewModel.canSearch,
            leading = { Icon(AppIcons.Search, contentDescription = null, Modifier.size(22.dp)) },
            trailing = if (query.isEmpty()) null else ({
                IconButton(onClick = { query = ""; message = null; pick(null) }) {
                    Icon(AppIcons.Close, stringResource(Res.string.place_search_clear), Modifier.size(20.dp))
                }
            }),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        )
        if (!viewModel.canSearch) {
            Text(stringResource(Res.string.place_search_off), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

    val chosen = picked
    when {
        chosen?.found != null -> Option(chosen.name, selected = true, detail = chosen.found.address) {}
        chosen == null -> {
            if (offerStores && query.isNotBlank()) {
                val chain = AnyStore.chainIn(query, suggestions.map { it.name })
                val stores = StoreType.matching(query).map(AnyStore::type) + listOfNotNull(chain)
                stores.forEach { store ->
                    StoreOption(store, selected = false, enabled = !busy) {
                        viewModel.useAnyStore(store)
                        onAdded()
                    }
                }
            }
            suggestions.forEach { suggestion ->
                // Even a single result can be the wrong one, so the user always picks.
                Option(suggestion.name, selected = false, detail = suggestion.detail, enabled = !busy) {
                    choose(suggestion)
                }
            }
        }
    }
    if (chosen != null) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(save, role = Role.Switch, onValueChange = { save = it })
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(Res.string.place_save_for_later), Modifier.weight(1f))
            Switch(save, onCheckedChange = null)
        }
        if (save) {
            SheetField(
                value = name,
                onValueChange = { name = it },
                placeholder = stringResource(Res.string.place_name),
                modifier = Modifier.padding(horizontal = 24.dp),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            )
        }
    }
    Button(
        onClick = {
            val place = chosen!!
            viewModel.usePlace(if (save) name else place.name, place.location, place.found, save)
            onAdded()
        },
        enabled = chosen != null && !busy && (!save || name.isNotBlank()),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 52.dp),
    ) { Text(stringResource(if (save) Res.string.place_save else Res.string.place_use)) }
}

/** "Any BILLA nearby": whichever store of the chain or type the user stays at. */
@Composable
private fun StoreOption(store: AnyStore, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val text = stringResource(Res.string.store_option, storeText(store)).replaceFirstChar { it.titlecase() }
    Option(text, selected, detail = stringResource(Res.string.store_option_detail), enabled = enabled, onClick = onClick)
}

/** Looks like the "Say or type it" field on the reminder screen. */
@Composable
private fun SheetField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        placeholder = { Text(placeholder) },
        leadingIcon = leading,
        trailingIcon = trailing,
        singleLine = true,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        shape = FieldShape,
    )
}

@Composable
private fun Title(text: StringResource) = Text(
    stringResource(text),
    Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
)

@Composable
internal fun Option(
    text: String,
    selected: Boolean,
    detail: String? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .selectable(selected, enabled, Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, enabled = enabled)
        Column(Modifier.padding(start = 16.dp)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
