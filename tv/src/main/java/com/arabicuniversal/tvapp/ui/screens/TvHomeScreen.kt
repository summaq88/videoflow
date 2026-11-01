package com.arabicuniversal.tvapp.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Button
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.presentation.AppViewModels
import com.arabicuniversal.core.presentation.HomeViewModel
import com.arabicuniversal.core.presentation.UiLabels
import com.arabicuniversal.tvapp.TvNavigator
import com.arabicuniversal.tvapp.ui.Ink
import com.arabicuniversal.tvapp.ui.ScreenPadding
import com.arabicuniversal.tvapp.ui.TextMid
import com.arabicuniversal.tvapp.ui.TvAccessBadge
import com.arabicuniversal.tvapp.ui.TvChannelRow
import com.arabicuniversal.tvapp.ui.TvPill
import com.arabicuniversal.tvapp.ui.TvProviderCard
import com.arabicuniversal.tvapp.ui.TvTileArt
import com.arabicuniversal.tvapp.ui.isArabicUi

@Composable
fun TvHomeScreen() {
    val vm: HomeViewModel = viewModel(factory = AppViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val open: (Channel) -> Unit = { TvNavigator.openChannel(context, it) }

    if (state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("…") }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        if (state.hero.isNotEmpty()) item("hero") { TvHero(state.hero, open) }
        item("continue") { TvChannelRow(stringResource(R.string.continue_watching), state.continueWatching, open) }
        item("recommended") { TvChannelRow(stringResource(R.string.recommended), state.recommended, open) }
        if (state.providers.isNotEmpty()) item("providers") {
            Column {
                Text(
                    stringResource(R.string.providers),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 18.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(state.providers, key = { it.id }) { p -> TvProviderCard(p) { TvNavigator.openProvider(context, p) } }
                }
            }
        }
        state.rows.forEach { (category, channels) ->
            item("row-${category.name}") { TvChannelRow(stringResource(UiLabels.category(category)), channels, open) }
        }
    }
}

@Composable
private fun TvHero(featured: List<Channel>, onOpen: (Channel) -> Unit) {
    val ar = isArabicUi()
    var index by remember { mutableIntStateOf(0) }
    val channel = featured[index.coerceIn(0, featured.lastIndex)]
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Box(Modifier.fillMaxWidth().height(340.dp)) {
        TvTileArt(channel, Modifier.fillMaxSize(), monogramSize = 120)
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to Ink, 0.55f to Ink.copy(alpha = 0.6f), 1f to Color.Transparent),
            ),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Ink)))
        Column(
            Modifier.align(Alignment.CenterStart).padding(horizontal = ScreenPadding).fillMaxWidth(0.55f),
        ) {
            TvAccessBadge(channel.access)
            Text(
                channel.title(ar),
                style = MaterialTheme.typography.displaySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
            if (channel.summary(ar).isNotBlank()) {
                Text(
                    channel.summary(ar),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextMid,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onOpen(channel) }, modifier = Modifier.focusRequester(focus)) {
                    Icon(if (channel.isPlayableInApp) Icons.Filled.PlayArrow else Icons.AutoMirrored.Filled.OpenInNew, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (channel.isPlayableInApp) R.string.play else R.string.open_official))
                }
                if (featured.size > 1) {
                    TvPill("${index + 1} / ${featured.size}  ›", onClick = { index = (index + 1) % featured.size })
                }
            }
        }
    }
}
