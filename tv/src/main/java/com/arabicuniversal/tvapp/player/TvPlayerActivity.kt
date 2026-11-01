@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.arabicuniversal.tvapp.player

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.media3.ui.PlayerView
import com.arabicuniversal.core.player.PlaybackRecovery.RecoveryState
import com.arabicuniversal.core.presentation.AppViewModels
import com.arabicuniversal.core.presentation.PlayerViewModel
import com.arabicuniversal.tvapp.ui.TvTheme

/**
 * Remote-first player:
 *  ▲/▼ or CH+/CH-  → previous/next channel (when controls are hidden)
 *  OK/Center       → show controls (play/pause, seek, CC, settings)
 *  MENU / INFO     → quality, audio & subtitle picker
 *  BACK            → hide controls, then exit
 */
class TvPlayerActivity : AppCompatActivity() {

    private val vm: PlayerViewModel by viewModels { AppViewModels.Factory }
    private lateinit var playerView: PlayerView
    private val showTracks = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        playerView = PlayerView(this).apply {
            player = vm.player
            useController = true
            controllerShowTimeoutMs = 4_000
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setShowSubtitleButton(true)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        val overlay = ComposeView(this).apply {
            setContent {
                TvTheme {
                    TvPlayerOverlay(
                        vm = vm,
                        showTracks = showTracks.value,
                        onDismissTracks = { showTracks.value = false },
                    )
                }
            }
        }
        setContentView(
            FrameLayout(this).apply {
                addView(playerView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                addView(overlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            },
        )
        playerView.requestFocus()
        intent.getStringExtra(EXTRA_CHANNEL_ID)?.let(vm::play)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_CHANNEL_ID)?.let(vm::play)
    }

    /** Key handled on ACTION_DOWN; its ACTION_UP is swallowed so PlayerView doesn't pop the controls. */
    private var consumedKey = KeyEvent.KEYCODE_UNKNOWN

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Error card is showing: let D-pad focus reach its Retry button.
        if (vm.state.value.recovery is RecoveryState.Failed) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP && event.keyCode == consumedKey) {
            consumedKey = KeyEvent.KEYCODE_UNKNOWN
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && handleKeyDown(event.keyCode)) {
            consumedKey = event.keyCode
            return true
        }
        return playerView.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
    }

    private fun handleKeyDown(keyCode: Int): Boolean {
        val controlsShown = playerView.isControllerFullyVisible
        return when (keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP -> { vm.zap(-1); true }
            KeyEvent.KEYCODE_CHANNEL_DOWN -> { vm.zap(+1); true }
            KeyEvent.KEYCODE_DPAD_UP -> !controlsShown && run { vm.zap(-1); true }
            KeyEvent.KEYCODE_DPAD_DOWN -> !controlsShown && run { vm.zap(+1); true }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_CAPTIONS -> { showTracks.value = true; true }
            KeyEvent.KEYCODE_BACK -> controlsShown && run { playerView.hideController(); true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> !controlsShown && run {
                playerView.showController()
                vm.showInfo()
                true
            }
            else -> false
        }
    }

    override fun onStart() {
        super.onStart()
        vm.player.play()
    }

    override fun onStop() {
        super.onStop()
        vm.player.pause()
    }

    companion object {
        const val EXTRA_CHANNEL_ID = "channel_id"
    }
}
