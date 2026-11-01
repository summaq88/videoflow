package com.arabicuniversal.mobile.player

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.arabicuniversal.core.presentation.AppViewModels
import com.arabicuniversal.core.presentation.PlayerViewModel
import com.arabicuniversal.mobile.cast.CastBridge
import com.arabicuniversal.mobile.ui.theme.AutTheme
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

class PlayerActivity : AppCompatActivity() {

    private val vm: PlayerViewModel by viewModels { AppViewModels.Factory }
    private val inPip = mutableStateOf(false)
    private var cast: CastBridge? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        intent.getStringExtra(EXTRA_CHANNEL_ID)?.let(vm::play)
        cast = CastBridge(this, vm)
        lifecycleScope.launch {
            vm.state.distinctUntilChangedBy { it.channel?.id }.collect { cast?.syncCurrentItem() }
        }
        updatePipParams()

        setContent {
            AutTheme {
                PlayerScreen(
                    vm = vm,
                    inPip = inPip.value,
                    castAvailable = cast?.isAvailable == true,
                    onBack = ::finish,
                    onEnterPip = ::enterPip,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_CHANNEL_ID)?.let(vm::play)
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setPictureInPictureParams(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .setAutoEnterEnabled(true)
                    .setSeamlessResizeEnabled(true)
                    .build(),
            )
        }
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature("android.software.picture_in_picture")
        ) {
            runCatching {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            }
        }
    }

    /** Android 8–11: enter PiP when the user presses Home while video plays (12+ uses auto-enter). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S && vm.player.isPlaying) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip.value = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        // Leaving PiP via the close button stops the activity: stop audio too.
        if (cast?.isCasting != true) vm.player.pause()
    }

    override fun onStart() {
        super.onStart()
        if (cast?.isCasting != true) vm.player.play()
    }

    override fun onDestroy() {
        cast?.release()
        cast = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CHANNEL_ID = "channel_id"
    }
}
