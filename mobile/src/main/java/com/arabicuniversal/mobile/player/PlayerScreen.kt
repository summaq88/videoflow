@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.arabicuniversal.mobile.player

import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.PlayerView
import androidx.mediarouter.app.MediaRouteButton
import com.arabicuniversal.core.R
import com.arabicuniversal.core.player.PlaybackRecovery.RecoveryState
import com.arabicuniversal.core.player.TrackOption
import com.arabicuniversal.core.player.TracksUi
import com.arabicuniversal.core.presentation.PlayerViewModel
import com.arabicuniversal.mobile.ui.theme.Gold
import com.arabicuniversal.mobile.ui.theme.isArabicUi
import com.google.android.gms.cast.framework.CastButtonFactory

@Composable
fun PlayerScreen(
    vm: PlayerViewModel,
    inPip: Boolean,
    castAvailable: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ar = isArabicUi()
    var controlsVisible by remember { mutableStateOf(true) }
    var showTracks by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = vm.player
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setShowSubtitleButton(true)
                    controllerShowTimeoutMs = 3_500
                    keepScreenOn = true
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { v -> controlsVisible = v == View.VISIBLE },
                    )
                }
            },
            update = { view ->
                view.useController = !inPip
                if (view.player !== vm.player) view.player = vm.player
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (!inPip) {
            AnimatedVisibility(controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.channel?.title(ar).orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        state.now?.let {
                            Text(
                                "${stringResource(R.string.now_playing)}: ${it.title}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Gold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = vm::toggleFavorite) {
                        Icon(
                            if (state.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            stringResource(if (state.isFavorite) R.string.remove_favorite else R.string.add_favorite),
                            tint = if (state.isFavorite) Gold else Color.White,
                        )
                    }
                    IconButton(onClick = { showTracks = true }) {
                        Icon(Icons.Filled.Tune, stringResource(R.string.tracks), tint = Color.White)
                    }
                    IconButton(onClick = onEnterPip) {
                        Icon(Icons.Filled.PictureInPictureAlt, stringResource(R.string.picture_in_picture), tint = Color.White)
                    }
                    if (castAvailable) {
                        AndroidView(
                            factory = { ctx ->
                                MediaRouteButton(ctx).also { CastButtonFactory.setUpMediaRouteButton(ctx, it) }
                            },
                            modifier = Modifier.size(48.dp),
                        )
                    }
                }
            }
        }

        when (val r = state.recovery) {
            is RecoveryState.Retrying -> StatusPill(Modifier.align(Alignment.Center)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Gold)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.reconnecting, r.attempt), color = Color.White)
            }
            is RecoveryState.Failed -> Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.playback_error), color = Color.White)
                Button(onClick = vm::retry, modifier = Modifier.padding(top = 12.dp)) { Text(stringResource(R.string.retry)) }
            }
            RecoveryState.Ok -> Unit
        }
    }

    if (showTracks && !inPip) {
        TrackSheet(
            tracks = state.tracks,
            onSelect = vm::selectTrack,
            onAutoQuality = vm::autoQuality,
            onSubtitlesOff = vm::subtitlesOff,
            onDismiss = { showTracks = false },
        )
    }
}

@Composable
private fun StatusPill(modifier: Modifier, content: @Composable () -> Unit) {
    Row(
        modifier
            .background(Color.Black.copy(alpha = 0.7f), MaterialTheme.shapes.extraLarge)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackSheet(
    tracks: TracksUi,
    onSelect: (TrackOption) -> Unit,
    onAutoQuality: () -> Unit,
    onSubtitlesOff: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SheetSection(stringResource(R.string.tracks_quality))
            OptionRow(stringResource(R.string.auto), tracks.videoAuto, onAutoQuality)
            tracks.video.forEach { OptionRow(it.label, !tracks.videoAuto && it.selected) { onSelect(it) } }

            SheetSection(stringResource(R.string.tracks_audio))
            if (tracks.audio.isEmpty()) NoOptions()
            tracks.audio.forEach { OptionRow(it.label, it.selected) { onSelect(it) } }

            SheetSection(stringResource(R.string.tracks_subtitles))
            OptionRow(stringResource(R.string.off), !tracks.textEnabled || tracks.text.none { it.selected }, onSubtitlesOff)
            tracks.text.forEach { OptionRow(it.label, tracks.textEnabled && it.selected) { onSelect(it) } }
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun SheetSection(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = Gold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
}

@Composable
private fun NoOptions() {
    Text(stringResource(R.string.no_options), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label)
    }
}
