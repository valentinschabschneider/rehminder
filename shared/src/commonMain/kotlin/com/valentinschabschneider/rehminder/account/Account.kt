package com.valentinschabschneider.rehminder.account

import com.valentinschabschneider.rehminder.data.SyncDao
import com.valentinschabschneider.rehminder.domain.AlertPlatform
import com.valentinschabschneider.rehminder.domain.ReminderEngine
import com.valentinschabschneider.rehminder.sync.Syncer
import com.valentinschabschneider.rehminder.sync.syncOnChange
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.postgrest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A Google ID token for a sign-in, and the nonce whose hash Google put into it. */
class GoogleCredential(val idToken: String, val rawNonce: String)

/** The platform's Google account picker. */
fun interface GoogleSignIn {
    /** Null when the user closed the picker. Throws when signing in failed. */
    suspend fun signIn(): GoogleCredential?
}

/** Asks the platform to sync again once the phone is online, after a sync failed. */
fun interface SyncScheduler {
    fun syncWhenOnline()
}

sealed interface AccountState {
    /** The stored sign-in isn't loaded yet. */
    data object Loading : AccountState
    data object SignedOut : AccountState
    data class SignedIn(val userId: String, val email: String?, val name: String?) : AccountState
}

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data class Syncing(val lastSyncedAt: Instant?) : SyncStatus
    data class Synced(val at: Instant) : SyncStatus
    data class Failed(val lastSyncedAt: Instant?) : SyncStatus
}

/**
 * The optional sign-in. Without it, everything stays on the phone. With it, changes sync shortly after
 * they are made, when the app opens and in the background.
 */
class Account(
    private val supabase: SupabaseClient,
    private val syncer: Syncer,
    private val dao: SyncDao,
    private val engine: ReminderEngine,
    private val alerts: AlertPlatform,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
) {
    var scheduler: SyncScheduler? = null

    val state: StateFlow<AccountState> = supabase.auth.sessionStatus.map { status ->
        when (status) {
            is SessionStatus.Initializing -> AccountState.Loading
            is SessionStatus.NotAuthenticated -> AccountState.SignedOut
            // A failed refresh is usually a phone without network. The sign-in stays.
            is SessionStatus.RefreshFailure, is SessionStatus.Authenticated -> {
                val user = supabase.auth.currentUserOrNull()
                if (user == null) {
                    AccountState.SignedOut
                } else {
                    AccountState.SignedIn(
                        userId = user.id,
                        email = user.email,
                        name = user.userMetadata?.get("full_name")?.let { (it as? JsonPrimitive)?.contentOrNull },
                    )
                }
            }
        }
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, AccountState.Loading)

    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    /** True while changes on this phone are waiting for their upload. */
    val hasUnsyncedChanges: StateFlow<Boolean> = dao.observeChangesToUpload().map { it.isNotEmpty() }
        .distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, false)

    private val syncMutex = Mutex()

    init {
        // Every change on the phone leads to an upload a few seconds later.
        scope.launch {
            val waiting = combine(state, dao.observeChangesToUpload()) { account, changes ->
                if (account is AccountState.SignedIn) changes.toSet() else emptySet()
            }
            syncOnChange(waiting.distinctUntilChanged()) { sync() }
        }
    }

    suspend fun awaitLoaded() {
        state.first { it != AccountState.Loading }
    }

    /** Fetches what changed on other phones while the app was closed. */
    fun onAppOpened() {
        scope.launch {
            awaitLoaded()
            sync()
        }
    }

    suspend fun signInWithGoogle(google: GoogleSignIn): Boolean {
        val credential = google.signIn() ?: return false
        supabase.auth.signInWith(IDToken) {
            idToken = credential.idToken
            provider = Google
            nonce = credential.rawNonce
        }
        // The phone's reminders from before the sign-in become part of the account.
        sync()
        return true
    }

    /** True when it worked. Without network, the sync is tried again once the phone is online. */
    suspend fun sync(): Boolean {
        var refresh: Job? = null
        val worked = syncMutex.withLock {
            // Not from [state], which may not have caught up with a sign-in that just happened.
            val userId = supabase.auth.currentUserOrNull()?.id ?: return false
            val last = lastSyncedAt()
            _syncStatus.value = SyncStatus.Syncing(last)
            try {
                syncer.sync(userId) { result ->
                    result.outdatedAlertIds.forEach(alerts::hide)
                    // On its own, so that it still happens when the sync is cancelled, such as by closing the sheet.
                    refresh = scope.async { engine.refresh() }
                }
                _syncStatus.value = SyncStatus.Synced(clock.now())
                true
            } catch (e: CancellationException) {
                _syncStatus.value = last?.let(SyncStatus::Synced) ?: SyncStatus.Idle
                throw e
            } catch (_: Exception) {
                _syncStatus.value = SyncStatus.Failed(last)
                scheduler?.syncWhenOnline()
                false
            }
        }
        // In the background, the phone may stop the app as soon as this returns.
        refresh?.join()
        return worked
    }

    private fun lastSyncedAt(): Instant? = when (val status = _syncStatus.value) {
        is SyncStatus.Synced -> status.at
        is SyncStatus.Syncing -> status.lastSyncedAt
        is SyncStatus.Failed -> status.lastSyncedAt
        SyncStatus.Idle -> null
    }

    /**
     * Uploads what is still waiting unless [discardUnsynced], then signs out and removes the account's
     * reminders from the phone. False when something is still waiting, also because the server refuses it, so the
     * user can decide.
     */
    suspend fun signOut(discardUnsynced: Boolean = false): Boolean {
        if (!discardUnsynced && !sync()) return false
        syncMutex.withLock {
            if (!discardUnsynced && dao.hasChangesToUpload()) return false
            // Not halfway: without the sign-in, the account's reminders must not stay.
            withContext(NonCancellable) {
                try {
                    supabase.auth.signOut()
                } catch (_: Exception) {
                    // Signing out on the server needs network. The sign-in on the phone is removed anyway.
                    supabase.auth.clearSession()
                }
                dao.allReminderIds().forEach(alerts::hide)
                dao.deleteEverything()
                _syncStatus.value = SyncStatus.Idle
            }
        }
        engine.refresh()
        return true
    }

    /**
     * Deletes the account and everything the server has. The reminders on this phone stay, as if there had never been
     * an account. False when it didn't work, and then nothing has changed.
     */
    suspend fun deleteAccount(): Boolean = syncMutex.withLock {
        // Not halfway: once the account is gone, the phone has to forget it too.
        withContext(NonCancellable) {
            if (supabase.auth.currentUserOrNull() == null) return@withContext false
            try {
                supabase.postgrest.rpc("delete_account")
            } catch (_: Exception) {
                return@withContext false
            }
            supabase.auth.clearSession()
            dao.keepWithoutAccount()
            _syncStatus.value = SyncStatus.Idle
            true
        }
    }
}
