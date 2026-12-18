package com.valentinschabschneider.rehminder.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.valentinschabschneider.rehminder.Preferences
import com.valentinschabschneider.rehminder.account.Account
import com.valentinschabschneider.rehminder.calendar.Calendars
import com.valentinschabschneider.rehminder.account.AccountState
import com.valentinschabschneider.rehminder.account.GoogleSignIn
import com.valentinschabschneider.rehminder.account.SyncStatus
import com.valentinschabschneider.rehminder.DailySummarySettings
import com.valentinschabschneider.rehminder.DevicePermissions
import com.valentinschabschneider.rehminder.ui.LocalDevice
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.tutorial_replay
import rehminder.shared.generated.resources.account_delete
import rehminder.shared.generated.resources.account_delete_explained
import rehminder.shared.generated.resources.account_delete_failed
import rehminder.shared.generated.resources.account_delete_question
import rehminder.shared.generated.resources.account_intro
import rehminder.shared.generated.resources.account_sign_in
import rehminder.shared.generated.resources.account_sign_in_failed
import rehminder.shared.generated.resources.account_sign_out
import rehminder.shared.generated.resources.account_sign_out_anyway
import rehminder.shared.generated.resources.account_sign_out_explained
import rehminder.shared.generated.resources.account_sign_out_question
import rehminder.shared.generated.resources.account_sign_out_unsynced
import rehminder.shared.generated.resources.account_signed_in_as
import rehminder.shared.generated.resources.account_sync_failed
import rehminder.shared.generated.resources.account_sync_now
import rehminder.shared.generated.resources.account_all_synced
import rehminder.shared.generated.resources.account_changes_waiting
import rehminder.shared.generated.resources.account_last_synced
import rehminder.shared.generated.resources.account_syncing
import rehminder.shared.generated.resources.account_title
import rehminder.shared.generated.resources.cancel

class AccountViewModel(private val account: Account) : ViewModel() {
    enum class Dialog { ConfirmSignOut, Unsynced, ConfirmDelete }

    data class Ui(
        val busy: Boolean = false,
        val signInFailed: Boolean = false,
        val deleteFailed: Boolean = false,
        val dialog: Dialog? = null,
    )

    val state: StateFlow<AccountState> = account.state
    val sync: StateFlow<SyncStatus> = account.syncStatus
    val hasUnsyncedChanges: StateFlow<Boolean> = account.hasUnsyncedChanges

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    /** The picker belongs to the current screen, so it is passed in instead of kept. */
    fun signIn(google: GoogleSignIn) = work {
        _ui.update { it.copy(signInFailed = false) }
        try {
            account.signInWithGoogle(google)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _ui.update { it.copy(signInFailed = true) }
        }
    }

    fun syncNow() = work { account.sync() }

    fun askSignOut() = _ui.update { it.copy(dialog = Dialog.ConfirmSignOut) }

    fun closeDialog() = _ui.update { it.copy(dialog = null) }

    fun signOut(discardUnsynced: Boolean) = work {
        _ui.update { it.copy(dialog = null) }
        if (!account.signOut(discardUnsynced)) _ui.update { it.copy(dialog = Dialog.Unsynced) }
    }

    fun askDelete() = _ui.update { it.copy(dialog = Dialog.ConfirmDelete, deleteFailed = false) }

    fun deleteAccount() = work {
        _ui.update { it.copy(dialog = null) }
        if (!account.deleteAccount()) _ui.update { it.copy(deleteFailed = true) }
    }

    private fun work(block: suspend () -> Unit) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _ui.update { it.copy(busy = false) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(
    viewModel: AccountViewModel,
    google: GoogleSignIn,
    dailySummary: DailySummarySettings,
    permissions: DevicePermissions,
    onClose: () -> Unit,
    onShowTutorial: () -> Unit,
    /** Shown once the calendar may be read. */
    calendars: Calendars? = null,
    preferences: Preferences? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sync by viewModel.sync.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val unsynced by viewModel.hasUnsyncedChanges.collectAsStateWithLifecycle()

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val account = state) {
                is AccountState.SignedIn -> SignedIn(account, sync, unsynced, ui, viewModel)
                else -> SignedOut(ui) { viewModel.signIn(google) }
            }
            DailySummarySetting(dailySummary, permissions)
            if (calendars != null && preferences != null && calendars.isAllowed) CalendarSwitches(calendars, preferences)
            TextButton(onClick = onShowTutorial, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.tutorial_replay))
            }
        }
    }

    when (ui.dialog) {
        AccountViewModel.Dialog.ConfirmSignOut -> ConfirmDialog(
            question = stringResource(Res.string.account_sign_out_question),
            text = stringResource(Res.string.account_sign_out_explained),
            confirm = stringResource(Res.string.account_sign_out),
            onConfirm = { viewModel.signOut(discardUnsynced = false) },
            onDismiss = viewModel::closeDialog,
        )
        AccountViewModel.Dialog.Unsynced -> ConfirmDialog(
            question = stringResource(Res.string.account_sign_out_question),
            text = stringResource(Res.string.account_sign_out_unsynced),
            confirm = stringResource(Res.string.account_sign_out_anyway),
            onConfirm = { viewModel.signOut(discardUnsynced = true) },
            onDismiss = viewModel::closeDialog,
        )
        AccountViewModel.Dialog.ConfirmDelete -> ConfirmDialog(
            question = stringResource(Res.string.account_delete_question),
            text = stringResource(Res.string.account_delete_explained),
            confirm = stringResource(Res.string.account_delete),
            onConfirm = viewModel::deleteAccount,
            onDismiss = viewModel::closeDialog,
            confirmColor = MaterialTheme.colorScheme.error,
        )
        null -> Unit
    }
}

@Composable
private fun Title(text: String) = Text(
    text,
    Modifier.semantics { heading() },
    style = MaterialTheme.typography.headlineSmall,
    fontWeight = FontWeight.Bold,
)

@Composable
private fun SignedOut(ui: AccountViewModel.Ui, onSignIn: () -> Unit) {
    Title(stringResource(Res.string.account_title))
    Text(stringResource(Res.string.account_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (ui.signInFailed) {
        Text(stringResource(Res.string.account_sign_in_failed), color = MaterialTheme.colorScheme.error)
    }
    Button(
        onClick = onSignIn,
        enabled = !ui.busy,
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(20.dp),
    ) { Text(stringResource(Res.string.account_sign_in), style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun SignedIn(
    account: AccountState.SignedIn,
    sync: SyncStatus,
    unsynced: Boolean,
    ui: AccountViewModel.Ui,
    viewModel: AccountViewModel,
) {
    Title(account.name ?: stringResource(Res.string.account_title))
    account.email?.let {
        Text(stringResource(Res.string.account_signed_in_as, it), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // The time of the last sync only matters while something is still waiting for it.
    val device = LocalDevice.current
    val lastSyncedAt = when (sync) {
        is SyncStatus.Synced -> sync.at
        is SyncStatus.Syncing -> sync.lastSyncedAt
        is SyncStatus.Failed -> sync.lastSyncedAt
        SyncStatus.Idle -> null
    }
    val waiting = when {
        lastSyncedAt != null -> stringResource(Res.string.account_last_synced, device.formatTime(lastSyncedAt))
        else -> stringResource(Res.string.account_changes_waiting)
    }
    val status = when {
        sync is SyncStatus.Syncing -> stringResource(Res.string.account_syncing)
        sync is SyncStatus.Failed -> stringResource(Res.string.account_sync_failed) + " " + waiting
        unsynced -> waiting
        else -> stringResource(Res.string.account_all_synced)
    }
    Text(
        status,
        color = if (sync is SyncStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = viewModel::syncNow,
        enabled = !ui.busy && sync !is SyncStatus.Syncing,
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(20.dp),
    ) { Text(stringResource(Res.string.account_sync_now), style = MaterialTheme.typography.titleMedium) }
    OutlinedButton(
        onClick = viewModel::askSignOut,
        enabled = !ui.busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(20.dp),
    ) { Text(stringResource(Res.string.account_sign_out), style = MaterialTheme.typography.titleMedium) }
    if (ui.deleteFailed) {
        Text(stringResource(Res.string.account_delete_failed), color = MaterialTheme.colorScheme.error)
    }
    TextButton(onClick = viewModel::askDelete, enabled = !ui.busy, modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(Res.string.account_delete),
            // Disabled, the button's own color shows that.
            color = if (ui.busy) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ConfirmDialog(
    question: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmColor: Color = Color.Unspecified,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(question) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = confirmColor) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
)
