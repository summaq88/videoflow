package com.arabicuniversal.tvapp.ui.screens

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.arabicuniversal.core.R
import com.arabicuniversal.core.presentation.AppViewModels
import com.arabicuniversal.core.presentation.EventItem
import com.arabicuniversal.core.presentation.HomeViewModel
import com.arabicuniversal.core.presentation.LibraryViewModel
import com.arabicuniversal.core.presentation.SportsViewModel
import com.arabicuniversal.tvapp.BuildConfig
import com.arabicuniversal.tvapp.TvNavigator
import com.arabicuniversal.tvapp.ui.Gold
import com.arabicuniversal.tvapp.ui.LiveRed
import com.arabicuniversal.tvapp.ui.Panel
import com.arabicuniversal.tvapp.ui.ScreenPadding
import com.arabicuniversal.tvapp.ui.TextMid
import com.arabicuniversal.tvapp.ui.TvBadge
import com.arabicuniversal.tvapp.ui.TvChannelRow
import com.arabicuniversal.tvapp.ui.TvPill
import com.arabicuniversal.tvapp.ui.isArabicUi
import java.text.DateFormat
import java.util.Date

@Composable
private fun ScreenTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 32.dp, bottom = 8.dp),
    )
}

// ------------------------------------------------------------------ Sports

@Composable
fun TvSportsScreen() {
    val vm: SportsViewModel = viewModel(factory = AppViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ar = isArabicUi()
    var pending by remember { mutableStateOf<EventItem?>(null) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val item = pending
        if (granted && item != null) vm.toggleReminder(item, context.getString(R.string.reminder_text, item.event.title(ar)))
        pending = null
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { ScreenTitle(stringResource(R.string.nav_sports)) }
        item { TvChannelRow(stringResource(R.string.cat_sports), state.sportsChannels) { TvNavigator.openChannel(context, it) } }
        item {
            Text(
                stringResource(R.string.upcoming_matches),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 12.dp),
            )
        }
        if (state.events.isEmpty()) {
            item { Text(stringResource(R.string.no_events), color = TextMid, modifier = Modifier.padding(horizontal = ScreenPadding)) }
        }
        items(state.events, key = { it.event.id }) { item ->
            val e = item.event
            Row(
                Modifier
                    .padding(horizontal = ScreenPadding, vertical = 6.dp)
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(e.competition(ar), color = Gold, style = MaterialTheme.typography.labelLarge)
                        if (item.isLiveNow) TvBadge(stringResource(R.string.live_now), LiveRed, Color.White, Modifier.padding(start = 10.dp))
                    }
                    Text(e.title(ar), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(Date(e.startMillis)),
                        color = TextMid,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val where = item.channel?.title(ar) ?: item.provider?.title(ar)
                    if (where != null) {
                        TvPill(
                            stringResource(R.string.watch_on, where),
                            onClick = {
                                val ch = item.channel
                                val p = item.provider
                                if (ch != null) TvNavigator.openChannel(context, ch) else if (p != null) TvNavigator.openProvider(context, p)
                            },
                            leading = { Icon(Icons.Filled.PlayArrow, null) },
                        )
                    }
                    if (!item.isLiveNow) {
                        TvPill(
                            stringResource(if (item.reminderSet) R.string.reminder_on else R.string.remind_me),
                            onClick = {
                                if (!item.reminderSet && Build.VERSION.SDK_INT >= 33) {
                                    pending = item
                                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    vm.toggleReminder(item, context.getString(R.string.reminder_text, e.title(ar)))
                                }
                            },
                            selected = item.reminderSet,
                            leading = { Icon(if (item.reminderSet) Icons.Filled.NotificationsActive else Icons.Filled.Notifications, null) },
                        )
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Library

@Composable
fun TvLibraryScreen() {
    val vm: LibraryViewModel = viewModel(factory = AppViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { ScreenTitle(stringResource(R.string.nav_library)) }
        item {
            if (state.favorites.isEmpty()) {
                Text(stringResource(R.string.empty_favorites), color = TextMid, modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 12.dp))
            }
            TvChannelRow(stringResource(R.string.favorites), state.favorites) { TvNavigator.openChannel(context, it) }
        }
        item { TvChannelRow(stringResource(R.string.recently_watched), state.recents) { TvNavigator.openChannel(context, it) } }
    }
}

// ------------------------------------------------------------------ Settings

@Composable
fun TvSettingsScreen() {
    val library: LibraryViewModel = viewModel(factory = AppViewModels.Factory)
    val home: HomeViewModel = viewModel(factory = AppViewModels.Factory)
    val context = LocalContext.current
    val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val cleared = stringResource(R.string.history_cleared)

    Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
        ScreenTitle(stringResource(R.string.nav_settings))
        Text(stringResource(R.string.language), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                "" to stringResource(R.string.lang_system),
                "ar" to stringResource(R.string.lang_ar),
                "en" to stringResource(R.string.lang_en),
            ).forEach { (tag, label) ->
                TvPill(
                    label,
                    onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
                    selected = if (tag.isEmpty()) current.isEmpty() else current.startsWith(tag),
                )
            }
        }
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvPill(stringResource(R.string.clear_history), onClick = {
                library.clearHistory()
                Toast.makeText(context, cleared, Toast.LENGTH_SHORT).show()
            })
            TvPill(stringResource(R.string.refresh_catalog), onClick = { home.refresh() })
        }
        Text(stringResource(R.string.about), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 20.dp))
        Text(
            stringResource(R.string.legal_notice),
            color = TextMid,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 8.dp).widthIn(max = 760.dp),
        )
        Text(
            stringResource(R.string.version, BuildConfig.VERSION_NAME),
            color = TextMid,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
