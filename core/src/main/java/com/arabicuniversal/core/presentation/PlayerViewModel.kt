package com.arabicuniversal.core.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.arabicuniversal.core.AppContainer
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Program
import com.arabicuniversal.core.player.PlaybackRecovery
import com.arabicuniversal.core.player.PlaybackRecovery.RecoveryState
import com.arabicuniversal.core.player.PlayerFactory
import com.arabicuniversal.core.player.TrackHelper
import com.arabicuniversal.core.player.TrackOption
import com.arabicuniversal.core.player.TracksUi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerUiState(
    val channel: Channel? = null,
    val isFavorite: Boolean = false,
    val now: Program? = null,
    val next: Program? = null,
    val recovery: RecoveryState = RecoveryState.Ok,
    val tracks: TracksUi = TracksUi(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val channelNumber: Int = 0,
    val infoVisible: Boolean = false,
)

/**
 * Owns the ExoPlayer so playback survives rotation and picture-in-picture transitions.
 * Shared by the mobile and TV players.
 */
class PlayerViewModel(app: Application, private val container: AppContainer) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    val player: ExoPlayer = container.playerFactory.create()

    private val recovery = PlaybackRecovery(app, player, viewModelScope) { s ->
        _state.update { it.copy(recovery = s) }
    }

    private var favorites: Set<String> = emptySet()
    private var zapList: List<Channel> = emptyList()
    private var infoJob: Job? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                _state.update { it.copy(tracks = TrackHelper.read(player)) }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
            }
        })
        viewModelScope.launch {
            container.libraryRepository.favoriteIds.collect { favs ->
                favorites = favs
                _state.update { it.copy(isFavorite = it.channel?.id in favs) }
            }
        }
        viewModelScope.launch {
            while (true) {
                refreshNowNext()
                delay(30_000)
            }
        }
    }

    fun play(channelId: String) {
        if (_state.value.channel?.id == channelId) return
        viewModelScope.launch {
            val repo = container.catalogRepository
            if (repo.catalog.value.channels.isEmpty()) repo.refresh()
            val catalog = repo.catalog.value
            zapList = catalog.channels.filter { it.isPlayableInApp }
            if (container.epgRepository.programs.value.isEmpty()) {
                container.epgRepository.refresh(catalog.channels)
            }
            catalog.channel(channelId)?.let(::start)
        }
    }

    private fun start(channel: Channel) {
        if (!channel.isPlayableInApp) return
        recovery.reset()
        player.setMediaItem(PlayerFactory.mediaItem(channel))
        player.prepare()
        player.playWhenReady = true
        _state.update {
            it.copy(
                channel = channel,
                isFavorite = channel.id in favorites,
                channelNumber = zapList.indexOfFirst { c -> c.id == channel.id } + 1,
                tracks = TracksUi(),
            )
        }
        refreshNowNext()
        showInfo()
        viewModelScope.launch { container.libraryRepository.markWatched(channel.id) }
    }

    /** Channel up/down (TV remote, swipe). */
    fun zap(delta: Int) {
        if (zapList.isEmpty()) return
        val current = zapList.indexOfFirst { it.id == _state.value.channel?.id }.coerceAtLeast(0)
        start(zapList[(current + delta).mod(zapList.size)])
    }

    fun showInfo(durationMs: Long = 4_000) {
        infoJob?.cancel()
        _state.update { it.copy(infoVisible = true) }
        infoJob = viewModelScope.launch {
            delay(durationMs)
            _state.update { it.copy(infoVisible = false) }
        }
    }

    fun toggleFavorite() {
        val id = _state.value.channel?.id ?: return
        viewModelScope.launch { container.libraryRepository.toggleFavorite(id) }
    }

    fun retry() = recovery.retryNow()

    fun selectTrack(option: TrackOption) {
        TrackHelper.select(player, option)
        _state.update { it.copy(tracks = TrackHelper.read(player)) }
    }

    fun autoQuality() {
        TrackHelper.auto(player, C.TRACK_TYPE_VIDEO)
        _state.update { it.copy(tracks = TrackHelper.read(player)) }
    }

    fun subtitlesOff() {
        TrackHelper.disableText(player)
        _state.update { it.copy(tracks = TrackHelper.read(player)) }
    }

    fun currentMediaItem(): MediaItem? = player.currentMediaItem

    private fun refreshNowNext() {
        val channel = _state.value.channel ?: return
        val (now, next) = container.epgRepository.nowNext(channel.guideKey)
        _state.update { it.copy(now = now, next = next) }
    }

    override fun onCleared() {
        recovery.release()
        player.release()
    }
}
