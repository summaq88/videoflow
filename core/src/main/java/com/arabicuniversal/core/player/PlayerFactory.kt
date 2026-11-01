@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.arabicuniversal.core.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.StreamType
import okhttp3.OkHttpClient

/**
 * Builds a tuned ExoPlayer: fast start (small initial buffer), generous rebuffer headroom for live,
 * adaptive bitrate, Arabic-first audio/subtitle preferences and decoder fallback for TV SoCs.
 */
class PlayerFactory(
    private val context: Context,
    private val http: OkHttpClient,
) {
    fun create(): ExoPlayer {
        val httpFactory = OkHttpDataSource.Factory(http).setUserAgent(USER_AGENT)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setPreferredAudioLanguages("ar", "en")
                    .setPreferredTextLanguages("ar", "en")
                    .setAllowVideoMixedMimeTypeAdaptiveness(true),
            )
        }

        val renderers = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setTrackSelector(trackSelector)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    companion object {
        const val USER_AGENT = "ArabicUniversalTV/1.0 (Android; Media3)"

        fun mediaItem(channel: Channel): MediaItem {
            val url = requireNotNull(channel.streamUrl) { "Channel ${channel.id} has no stream URL" }
            val mime = when (channel.streamType) {
                StreamType.HLS -> MimeTypes.APPLICATION_M3U8
                StreamType.DASH -> MimeTypes.APPLICATION_MPD
                StreamType.PROGRESSIVE -> MimeTypes.VIDEO_MP4
                StreamType.EXTERNAL -> null
            }
            val builder = MediaItem.Builder()
                .setMediaId(channel.id)
                .setUri(Uri.parse(url))
                .setMimeType(mime)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(channel.name)
                        .setDisplayTitle(channel.nameAr.ifBlank { channel.name })
                        .setArtworkUri(channel.logoUrl?.let(Uri::parse))
                        .build(),
                )
            channel.drm?.let { drm ->
                val scheme = when (drm.scheme.lowercase()) {
                    "playready" -> C.PLAYREADY_UUID
                    "clearkey" -> C.CLEARKEY_UUID
                    else -> C.WIDEVINE_UUID
                }
                builder.setDrmConfiguration(
                    MediaItem.DrmConfiguration.Builder(scheme).setLicenseUri(drm.licenseUrl).build(),
                )
            }
            if (channel.isLive) {
                builder.setLiveConfiguration(
                    MediaItem.LiveConfiguration.Builder().setMaxPlaybackSpeed(1.04f).build(),
                )
            }
            return builder.build()
        }
    }
}
