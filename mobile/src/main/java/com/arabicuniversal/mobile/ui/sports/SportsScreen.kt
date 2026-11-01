package com.arabicuniversal.mobile.ui.sports

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.core.presentation.EventItem
import com.arabicuniversal.core.presentation.SportsViewModel
import com.arabicuniversal.mobile.ui.components.Badge
import com.arabicuniversal.mobile.ui.components.ChannelRow
import com.arabicuniversal.mobile.ui.components.SectionTitle
import com.arabicuniversal.mobile.ui.theme.Gold
import com.arabicuniversal.mobile.ui.theme.LiveRed
import com.arabicuniversal.mobile.ui.theme.isArabicUi
import java.text.DateFormat
import java.util.Date

@Composable
fun SportsScreen(vm: SportsViewModel, onOpen: (Channel) -> Unit, onOpenProvider: (Provider) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ar = isArabicUi()
    var pending by remember { mutableStateOf<EventItem?>(null) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val item = pending
        if (granted && item != null) {
            vm.toggleReminder(item, context.getString(R.string.reminder_text, item.event.title(ar)))
        }
        pending = null
    }

    fun toggle(item: EventItem) {
        if (!item.reminderSet && Build.VERSION.SDK_INT >= 33) {
            pending = item
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.toggleReminder(item, context.getString(R.string.reminder_text, item.event.title(ar)))
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { ChannelRow(stringResource(R.string.cat_sports), state.sportsChannels, onOpen) }
        item { SectionTitle(stringResource(R.string.upcoming_matches)) }
        if (state.events.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.no_events),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        items(state.events, key = { it.event.id }) { item ->
            EventCard(
                item = item,
                ar = ar,
                onWatch = {
                    when {
                        item.channel != null -> onOpen(item.channel!!)
                        item.provider != null -> onOpenProvider(item.provider!!)
                    }
                },
                onToggleReminder = { toggle(item) },
            )
        }
    }
}

@Composable
private fun EventCard(item: EventItem, ar: Boolean, onWatch: () -> Unit, onToggleReminder: () -> Unit) {
    val e = item.event
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                e.competition(ar),
                color = Gold,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.isLiveNow) Badge(stringResource(R.string.live_now), LiveRed, androidx.compose.ui.graphics.Color.White)
        }
        Text(e.title(ar), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
        Text(
            DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(Date(e.startMillis)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val where = item.channel?.title(ar) ?: item.provider?.title(ar)
            if (where != null) {
                FilledTonalButton(onClick = onWatch) { Text(stringResource(R.string.watch_on, where), maxLines = 1) }
            }
            if (!item.isLiveNow) {
                OutlinedButton(onClick = onToggleReminder) {
                    Icon(if (item.reminderSet) Icons.Filled.NotificationsActive else Icons.Filled.Notifications, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (item.reminderSet) R.string.reminder_on else R.string.remind_me))
                }
            }
        }
    }
}
