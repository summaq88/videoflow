package com.arabicuniversal.mobile.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.arabicuniversal.core.R
import com.arabicuniversal.core.presentation.AppViewModels
import com.arabicuniversal.core.presentation.HomeViewModel
import com.arabicuniversal.core.presentation.LibraryViewModel
import com.arabicuniversal.core.presentation.SearchViewModel
import com.arabicuniversal.core.presentation.SportsViewModel
import com.arabicuniversal.mobile.Navigator
import com.arabicuniversal.mobile.ui.home.HomeScreen
import com.arabicuniversal.mobile.ui.library.LibraryScreen
import com.arabicuniversal.mobile.ui.search.SearchScreen
import com.arabicuniversal.mobile.ui.settings.SettingsScreen
import com.arabicuniversal.mobile.ui.sports.SportsScreen

private enum class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector) {
    Home("home", R.string.nav_home, Icons.Filled.Home),
    Search("search", R.string.nav_search, Icons.Filled.Search),
    Sports("sports", R.string.nav_sports, Icons.Filled.SportsSoccer),
    Library("library", R.string.nav_library, Icons.Filled.VideoLibrary),
    Settings("settings", R.string.nav_settings, Icons.Filled.Settings),
}

@Composable
fun MobileApp() {
    val nav = rememberNavController()
    val context = LocalContext.current
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, null) },
                        label = { Text(stringResource(tab.label)) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            NavHost(nav, startDestination = Tab.Home.route) {
                composable(Tab.Home.route) {
                    val vm: HomeViewModel = viewModel(factory = AppViewModels.Factory)
                    val state by vm.state.collectAsStateWithLifecycle()
                    HomeScreen(
                        state = state,
                        onOpen = { Navigator.openChannel(context, it) },
                        onOpenProvider = { Navigator.openProvider(context, it) },
                        onSeeSports = { nav.navigate(Tab.Sports.route) },
                    )
                }
                composable(Tab.Search.route) {
                    val vm: SearchViewModel = viewModel(factory = AppViewModels.Factory)
                    SearchScreen(vm, onOpen = { Navigator.openChannel(context, it) }, onOpenProvider = { Navigator.openProvider(context, it) })
                }
                composable(Tab.Sports.route) {
                    val vm: SportsViewModel = viewModel(factory = AppViewModels.Factory)
                    SportsScreen(vm, onOpen = { Navigator.openChannel(context, it) }, onOpenProvider = { Navigator.openProvider(context, it) })
                }
                composable(Tab.Library.route) {
                    val vm: LibraryViewModel = viewModel(factory = AppViewModels.Factory)
                    LibraryScreen(vm, onOpen = { Navigator.openChannel(context, it) })
                }
                composable(Tab.Settings.route) {
                    val vm: LibraryViewModel = viewModel(factory = AppViewModels.Factory)
                    val home: HomeViewModel = viewModel(factory = AppViewModels.Factory)
                    SettingsScreen(onClearHistory = { vm.clearHistory() }, onRefreshCatalog = { home.refresh() })
                }
            }
        }
    }
}
