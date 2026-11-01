@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.arabicuniversal.mobile.cast

import android.content.Context
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.arabicuniversal.core.presentation.PlayerViewModel

/** Uses Google's Default Media Receiver; swap in your own receiver app ID for branding. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder()
            .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/**
 * Moves playback between the phone and a Chromecast. When a cast session starts, the current
 * stream continues on the TV; when it ends, local playback resumes.
 * Silently disabled on devices without Google Play services.
 */
class CastBridge(context: Context, private val vm: PlayerViewModel) : SessionAvailabilityListener {

    private val castContext: CastContext? = runCatching { CastContext.getSharedInstance(context) }.getOrNull()
    private val castPlayer: CastPlayer? = castContext?.let { CastPlayer(it) }

    val isAvailable: Boolean get() = castPlayer != null
    val isCasting: Boolean get() = castPlayer?.isCastSessionAvailable == true

    init {
        castPlayer?.setSessionAvailabilityListener(this)
        if (isCasting) onCastSessionAvailable()
    }

    override fun onCastSessionAvailable() {
        val item = vm.currentMediaItem() ?: return
        vm.player.pause()
        castPlayer?.apply {
            setMediaItem(item)
            prepare()
            play()
        }
    }

    override fun onCastSessionUnavailable() {
        vm.player.play()
    }

    /** Called after channel change so the receiver follows the phone. */
    fun syncCurrentItem() {
        if (isCasting) onCastSessionAvailable()
    }

    fun release() {
        castPlayer?.setSessionAvailabilityListener(null)
        castPlayer?.release()
    }
}
