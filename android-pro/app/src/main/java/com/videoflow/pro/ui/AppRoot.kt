package com.videoflow.pro.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.videoflow.pro.R

enum class Screen { HOME, DOWNLOADS, SETTINGS }

/** Navigation requests coming from notifications / share intents. */
data class NavRequest(val screen: Screen, val tab: DlTab = DlTab.ACTIVE, val stamp: Long = System.nanoTime())

@Composable
fun AppRoot(vm: MainViewModel, nav: NavRequest?) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var dlTab by rememberSaveable { mutableStateOf(DlTab.ACTIVE) }
    var accounts by rememberSaveable { mutableStateOf(false) }
    var playing by rememberSaveable { mutableStateOf<String?>(null) }
    val items by vm.downloads.collectAsState()
    val snack = remember { SnackbarHostState() }
    val ctx = LocalContext.current

    LaunchedEffect(nav) { nav?.let { screen = it.screen; dlTab = it.tab; accounts = false; playing = null } }
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is UiEvent.Added -> snack.showSnackbar(ctx.getString(R.string.added_fmt, e.title))
                is UiEvent.Message -> snack.showSnackbar(ctx.getString(e.res))
                UiEvent.OpenDownloads -> screen = Screen.DOWNLOADS
            }
        }
    }

    val playItem = playing?.let { id -> items.firstOrNull { it.id == id } }
    if (playItem != null) {
        BackHandler { playing = null }
        PlayerScreen(playItem) { playing = null }
        return
    }
    if (accounts) {
        BackHandler { accounts = false }
        Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = MaterialTheme.colorScheme.background) { AccountsScreen { accounts = false } }
        return
    }
    if (screen != Screen.HOME) BackHandler { screen = Screen.HOME }

    val activeCount = items.count { it.state.isActive }
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            item(selected = screen == Screen.HOME, onClick = { screen = Screen.HOME }, modifier = Modifier.testTag("nav_home"),
                icon = { Icon(Icons.Filled.Home, null) }, label = { Text(stringResource(R.string.nav_home)) })
            item(selected = screen == Screen.DOWNLOADS, onClick = { screen = Screen.DOWNLOADS }, modifier = Modifier.testTag("nav_downloads"),
                icon = { BadgedBox(badge = { if (activeCount > 0) Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Text("$activeCount") } }) { Icon(VfIcons.Download, null) } },
                label = { Text(stringResource(R.string.nav_downloads)) })
            item(selected = screen == Screen.SETTINGS, onClick = { screen = Screen.SETTINGS }, modifier = Modifier.testTag("nav_settings"),
                icon = { Icon(Icons.Filled.Settings, null) }, label = { Text(stringResource(R.string.nav_settings)) })
        },
    ) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            AnimatedContent(screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { s ->
                when (s) {
                    Screen.HOME -> HomeScreen(vm, onSettings = { screen = Screen.SETTINGS }, onOpenDownloads = { dlTab = DlTab.ACTIVE; screen = Screen.DOWNLOADS }, onAccounts = { accounts = true })
                    Screen.DOWNLOADS -> DownloadsScreen(vm, dlTab) { playing = it.id }
                    Screen.SETTINGS -> SettingsScreen(vm) { accounts = true }
                }
            }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
        }
    }
}
