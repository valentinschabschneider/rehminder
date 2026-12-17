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

private const val HOME = "home"
private const val EDIT = "edit"

@Composable
fun App(container: AppContainer, permissions: DevicePermissions, googleSignIn: GoogleSignIn) {
    val navigation = rememberNavController()

    @Composable
    fun Edit(id: String?) = EditScreen(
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
            )
        },
        permissions,
        onClose = { navigation.popBackStack(HOME, inclusive = false) },
    )

    CompositionLocalProvider(LocalDevice provides container.device) {
        RehminderTheme {
            NavHost(navigation, startDestination = HOME) {
                composable(HOME) {
                    val account by container.account.state.collectAsStateWithLifecycle()
                    var showAccount by rememberSaveable { mutableStateOf(false) }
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
                            onClose = { showAccount = false },
                        )
                    }
                }
                composable(EDIT) { Edit(id = null) }
                composable("$EDIT/{id}") { entry -> Edit(entry.arguments?.read { getStringOrNull("id") }) }
            }
        }
    }
}
