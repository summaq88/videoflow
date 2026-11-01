package com.arabicuniversal.mobile.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.core.domain.model.SportEvent
import com.arabicuniversal.core.presentation.HomeUiState
import com.arabicuniversal.core.presentation.UiLabels
import com.arabicuniversal.mobile.ui.components.AccessBadge
import com.arabicuniversal.mobile.ui.components.ChannelRow
import com.arabicuniversal.mobile.ui.components.ChannelTileArt
import com.arabicuniversal.mobile.ui.components.ProviderChip
import com.arabicuniversal.mobile.ui.components.SectionTitle
import com.arabicuniversal.mobile.ui.theme.Gold
import com.arabicuniversal.mobile.ui.theme.Ink
import com.arabicuniversal.mobile.ui.theme.isArabicUi
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(
    state: HomeUiState,
    onOpen: (Channel) -> Unit,
    onOpenProvider: (Provider) -> Unit,
    onSeeSports: () -> Unit,
) {
    if (state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (state.hero.isNotEmpty()) item("hero") { HeroPager(state.hero, onOpen) }
        item("continue") { ChannelRow(stringResource(R.string.continue_watching), state.continueWatching, onOpen) }
        item("recommended") { ChannelRow(stringResource(R.string.recommended), state.recommended, onOpen) }
        if (state.upcoming.isNotEmpty()) item("matches") { MatchesRow(state, onSeeSports) }
        if (state.providers.isNotEmpty()) item("providers") {
            SectionTitle(stringResource(R.string.providers))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.providers, key = { it.id }) { ProviderChip(it) { onOpenProvider(it) } }
            }
        }
        state.rows.forEach { (category, channels) ->
            item("row-${category.name}") { ChannelRow(stringResource(UiLabels.category(category)), channels, onOpen) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeroPager(channels: List<Channel>, onOpen: (Channel) -> Unit) {
    val pager = rememberPagerState { channels.size }
    HorizontalPager(pager, Modifier.fillMaxWidth().height(380.dp)) { page ->
        Hero(channels[page], onOpen)
    }
}

@Composable
private fun Hero(channel: Channel, onOpen: (Channel) -> Unit) {
    val ar = isArabicUi()
    Box(Modifier.fillMaxSize()) {
        ChannelTileArt(channel, Modifier.fillMaxSize(), monogramSize = 96)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.35f to Color.Transparent, 1f to Ink),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            AccessBadge(channel.access)
            Text(
                channel.title(ar),
                style = MaterialTheme.typography.headlineLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (channel.summary(ar).isNotBlank()) {
                Text(
                    channel.summary(ar),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Button(onClick = { onOpen(channel) }) {
                Icon(if (channel.isPlayableInApp) Icons.Filled.PlayArrow else Icons.AutoMirrored.Filled.OpenInNew, null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (channel.isPlayableInApp) R.string.play else R.string.open_official))
            }
        }
    }
}

@Composable
private fun MatchesRow(state: HomeUiState, onSeeAll: () -> Unit) {
    val ar = isArabicUi()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(stringResource(R.string.upcoming_matches), Modifier.weight(1f))
        TextButton(onClick = onSeeAll, modifier = Modifier.padding(end = 8.dp)) { Text(stringResource(R.string.nav_sports)) }
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(state.upcoming, key = { it.id }) { MatchCard(it, ar, onSeeAll) }
    }
}

@Composable
private fun MatchCard(event: SportEvent, ar: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .width(240.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Gold))
            Text(
                event.competition(ar),
                style = MaterialTheme.typography.labelMedium,
                color = Gold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Text(
            event.title(ar),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(event.startMillis)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
