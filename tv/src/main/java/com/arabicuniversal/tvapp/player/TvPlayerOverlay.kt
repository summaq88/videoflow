package com.arabicuniversal.tvapp.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.arabicuniversal.core.R
import com.arabicuniversal.core.player.PlaybackRecovery.RecoveryState
import com.arabicuniversal.core.player.TracksUi
import com.arabicuniversal.core.presentation.PlayerViewModel
import com.arabicuniversal.tvapp.ui.Gold
import com.arabicuniversal.tvapp.ui.Panel
import com.arabicuniversal.tvapp.ui.TextMid
import com.arabicuniversal.tvapp.ui.TvAccessBadge
import com.arabicuniversal.tvapp.ui.TvPill
import com.arabicuniversal.tvapp.ui.isArabicUi
import java.text.DateFormat
import java.util.Date

@Composable
fun TvPlayerOverlay(vm: PlayerViewModel, showTracks: Boolean, onDismissTracks: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ar = isArabicUi()
    val time = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    Box(Modifier.fillMaxSize()) {
        // Channel banner after zapping / OK
        AnimatedVisibility(
            visible = state.infoVisible && state.channel != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            val channel = state.channel ?: return@AnimatedVisibility
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)))
                    .padding(horizontal = 48.dp, vertical = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    state.channelNumber.toString().padStart(3, '0'),
                    style = MaterialTheme.typography.displaySmall,
                    color = Gold,
                )
                Column(Modifier.padding(start = 24.dp).weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(channel.title(ar), style = MaterialTheme.typography.headlineSmall, color = Color.White)
                        TvAccessBadge(channel.access, Modifier.padding(start = 12.dp))
                    }
                    state.now?.let {
                        Text(
                            "${stringResource(R.string.now_playing)} · ${time.format(Date(it.startMillis))}  ${it.title}",
                            color = Color.White, style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    state.next?.let {
                        Text(
                            "${stringResource(R.string.up_next)} · ${time.format(Date(it.startMillis))}  ${it.title}",
                            color = TextMid, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(stringResource(R.string.tv_hint_zap), color = TextMid, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        when (val r = state.recovery) {
            is RecoveryState.Retrying -> Text(
                stringResource(R.string.reconnecting, r.attempt),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            )
            is RecoveryState.Failed -> Column(
                Modifier.align(Alignment.Center).background(Panel, RoundedCornerShape(16.dp)).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.playback_error), color = Color.White)
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                TvPill(stringResource(R.string.retry), onClick = vm::retry, modifier = Modifier.padding(top = 16.dp).focusRequester(focus))
            }
            RecoveryState.Ok -> Unit
        }
    }

    if (showTracks) {
        TvTracksDialog(
            tracks = state.tracks,
            onSelect = { vm.selectTrack(it); onDismissTracks() },
            onAuto = { vm.autoQuality(); onDismissTracks() },
            onSubsOff = { vm.subtitlesOff(); onDismissTracks() },
            onDismiss = onDismissTracks,
        )
    }
}

@Composable
private fun TvTracksDialog(
    tracks: TracksUi,
    onSelect: (com.arabicuniversal.core.player.TrackOption) -> Unit,
    onAuto: () -> Unit,
    onSubsOff: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        LazyColumn(
            Modifier
                .width(520.dp)
                .background(Panel, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Header(stringResource(R.string.tracks_quality)) }
            item {
                TvPill(stringResource(R.string.auto), onAuto, Modifier.fillMaxWidth().focusRequester(first), selected = tracks.videoAuto)
            }
            tracks.video.forEach { opt ->
                item { TvPill(opt.label, { onSelect(opt) }, Modifier.fillMaxWidth(), selected = !tracks.videoAuto && opt.selected) }
            }
            item { Header(stringResource(R.string.tracks_audio)) }
            if (tracks.audio.isEmpty()) item { Text(stringResource(R.string.no_options), color = TextMid) }
            tracks.audio.forEach { opt ->
                item { TvPill(opt.label, { onSelect(opt) }, Modifier.fillMaxWidth(), selected = opt.selected) }
            }
            item { Header(stringResource(R.string.tracks_subtitles)) }
            item {
                TvPill(
                    stringResource(R.string.off), onSubsOff, Modifier.fillMaxWidth(),
                    selected = !tracks.textEnabled || tracks.text.none { it.selected },
                )
            }
            tracks.text.forEach { opt ->
                item { TvPill(opt.label, { onSelect(opt) }, Modifier.fillMaxWidth(), selected = tracks.textEnabled && opt.selected) }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, color = Gold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
}
