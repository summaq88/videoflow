package com.arabicuniversal.core.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Automatic recovery from temporary failures:
 *  - live stream fell behind the window -> jump back to the live edge
 *  - network / HTTP errors -> exponential back-off retries (1s, 2s, 4s … 16s)
 *  - connectivity returns -> retry immediately
 */
class PlaybackRecovery(
    context: Context,
    private val player: Player,
    private val scope: CoroutineScope,
    private val onStateChanged: (RecoveryState) -> Unit,
) : Player.Listener {

    sealed interface RecoveryState {
        data object Ok : RecoveryState
        data class Retrying(val attempt: Int) : RecoveryState
        data class Failed(val code: Int, val message: String?) : RecoveryState
    }

    private var attempts = 0
    private var retryJob: Job? = null
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch {
                if (player.playerError != null) retryNow()
            }
        }
    }

    init {
        player.addListener(this)
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
    }

    override fun onPlayerError(error: PlaybackException) {
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition()
            player.prepare()
            return
        }
        if (!error.isRecoverable() || attempts >= MAX_ATTEMPTS) {
            onStateChanged(RecoveryState.Failed(error.errorCode, error.message))
            return
        }
        attempts++
        onStateChanged(RecoveryState.Retrying(attempts))
        retryJob?.cancel()
        retryJob = scope.launch {
            delay((1000L shl (attempts - 1)).coerceAtMost(16_000L))
            retryNow()
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) {
            attempts = 0
            onStateChanged(RecoveryState.Ok)
        }
    }

    /** Manual retry (e.g. the user presses "Retry"). */
    fun retryNow() {
        retryJob?.cancel()
        if (player.isCurrentMediaItemLive) player.seekToDefaultPosition()
        player.prepare()
        player.play()
    }

    fun reset() {
        attempts = 0
        retryJob?.cancel()
        onStateChanged(RecoveryState.Ok)
    }

    fun release() {
        retryJob?.cancel()
        player.removeListener(this)
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
    }

    private fun PlaybackException.isRecoverable(): Boolean = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_TIMEOUT,
        PlaybackException.ERROR_CODE_UNSPECIFIED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        -> true
        else -> false
    }

    private companion object {
        const val MAX_ATTEMPTS = 5
    }
}
