package com.valentinschabschneider.rehminder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.savedstate.read
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.valentinschabschneider.rehminder.account.AccountState
import com.valentinschabschneider.rehminder.account.GoogleSignIn
import com.valentinschabschneider.rehminder.ui.account.AccountSheet
import com.valentinschabschneider.rehminder.ui.account.AccountViewModel
import com.valentinschabschneider.rehminder.ui.LocalDevice
import com.valentinschabschneider.rehminder.ui.RehminderTheme
import com.valentinschabschneider.rehminder.ui.edit.EditScreen
import com.valentinschabschneider.rehminder.ui.edit.EditViewModel
import com.valentinschabschneider.rehminder.ui.home.HomeScreen
import com.valentinschabschneider.rehminder.ui.home.HomeViewModel
import com.valentinschabschneider.rehminder.ui.tutorial.SignInOffer
import com.valentinschabschneider.rehminder.ui.tutorial.WelcomeScreen
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.first

private const val HOME = "home"
private const val EDIT = "edit"
private const val WELCOME = "welcome"
private const val TUTORIAL = "tutorial"

@Composable
fun App(
    container: AppContainer,
    permissions: DevicePermissions,
    googleSignIn: GoogleSignIn,
    /** A reminder to show right away, because an alert asked for it. */
    toOpen: String? = null,
    onOpened: () -> Unit = {},
) {
    val navigation = rememberNavController()
    val preferences = container.preferences
    val firstLaunch = remember { !preferences.tutorialDone }
    var showAccount by rememberSaveable { mutableStateOf(false) }
    var offerSignIn by rememberSaveable { mutableStateOf(false) }

    /** Leaves the tutorial for the list, also when it was skipped. */
    fun finishTutorial(saved: Boolean) {
        preferences.tutorialDone = true
        offerSignIn = saved && container.account.state.value !is AccountState.SignedIn
        navigation.navigate(HOME) { popUpTo(navigation.graph.id) { inclusive = true } }
    }

    if (firstLaunch) {
        LaunchedEffect(Unit) {
            // Someone who used the app before this version already knows it.
            if (container.repository.reminders.first().isNotEmpty()) finishTutorial(saved = false)
        }
    }

    @Composable
    fun Edit(id: String?, tutorial: Boolean = false) = EditScreen(
        viewModel {
            EditViewModel(
                id,
                container.repository,
                container.engine,
                container.device,
                container.placeSearch,
                container.reminderParser,
                canUnderstand = container.account.state.map { it is AccountState.SignedIn },
                trips = container.tripPlanner,
                calendars = container.calendars,
                preferences = container.preferences,
            )
        },
        permissions,
        onClose = {
            if (tutorial) finishTutorial(saved = false) else navigation.popBackStack(HOME, inclusive = false)
        },
        tutorial = tutorial,
        onSaved = {
            if (tutorial) finishTutorial(saved = true) else navigation.popBackStack(HOME, inclusive = false)
        },
    )

    if (toOpen != null) {
        LaunchedEffect(toOpen) {
            if (firstLaunch) finishTutorial(saved = false)
            navigation.navigate("$EDIT/$toOpen") { popUpTo(HOME) }
            onOpened()
        }
    }

    CompositionLocalProvider(LocalDevice provides container.device) {
        RehminderTheme {
            NavHost(navigation, startDestination = if (firstLaunch) WELCOME else HOME) {
                composable(WELCOME) {
                    WelcomeScreen(
                        onStart = { navigation.navigate(TUTORIAL) { launchSingleTop = true } },
                        onSkip = { finishTutorial(saved = false) },
                    )
                }
                composable(TUTORIAL) { Edit(id = null, tutorial = true) }
                composable(HOME) {
                    val account by container.account.state.collectAsStateWithLifecycle()
                    HomeScreen(
                        viewModel { HomeViewModel(container.repository, container.engine) },
                        permissions,
                        onAdd = { navigation.navigate(EDIT) { launchSingleTop = true } },
                        onOpen = { navigation.navigate("$EDIT/$it") { launchSingleTop = true } },
                        signedIn = account is AccountState.SignedIn,
                        onAccount = { showAccount = true },
                    )
                    if (showAccount) {
                        AccountSheet(
                            viewModel { AccountViewModel(container.account) },
                            googleSignIn,
                            container.dailySummary,
                            permissions,
                            onClose = { showAccount = false },
                            calendars = container.calendars,
                            preferences = container.preferences,
                            onShowTutorial = {
                                showAccount = false
                                navigation.navigate(WELCOME) { launchSingleTop = true }
                            },
                        )
                    }
                    if (offerSignIn) {
                        SignInOffer(
                            onSignIn = {
                                offerSignIn = false
                                showAccount = true
                            },
                            onNotNow = { offerSignIn = false },
                        )
                    }
                }
                composable(EDIT) { Edit(id = null) }
                composable("$EDIT/{id}") { entry -> Edit(entry.arguments?.read { getStringOrNull("id") }) }
            }
        }
    }
}
