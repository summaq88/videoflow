package com.arabicuniversal.core.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import java.util.Locale

data class TrackOption(
    val type: Int,
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean,
)

data class TracksUi(
    val video: List<TrackOption> = emptyList(),
    val audio: List<TrackOption> = emptyList(),
    val text: List<TrackOption> = emptyList(),
    val videoAuto: Boolean = true,
    val textEnabled: Boolean = true,
)

/** Quality, audio-language and subtitle selection on top of Media3 track overrides. */
object TrackHelper {

    fun read(player: Player, locale: Locale = Locale.getDefault()): TracksUi {
        val params = player.trackSelectionParameters
        return TracksUi(
            video = options(player, C.TRACK_TYPE_VIDEO, locale).sortedByDescending { it.label.substringBefore('p').toIntOrNull() ?: 0 },
            audio = options(player, C.TRACK_TYPE_AUDIO, locale),
            text = options(player, C.TRACK_TYPE_TEXT, locale),
            videoAuto = params.overrides.values.none { it.type == C.TRACK_TYPE_VIDEO },
            textEnabled = C.TRACK_TYPE_TEXT !in params.disabledTrackTypes,
        )
    }

    private fun options(player: Player, type: Int, locale: Locale): List<TrackOption> {
        val result = mutableListOf<TrackOption>()
        player.currentTracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != type) return@forEachIndexed
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                result += TrackOption(type, groupIndex, i, label(group.getTrackFormat(i), type, locale), group.isTrackSelected(i))
            }
        }
        return result.distinctBy { it.label }
    }

    fun select(player: Player, option: TrackOption) {
        val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(option.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
    }

    fun auto(player: Player, type: Int) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, false)
            .build()
    }

    fun disableText(player: Player) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    private fun label(format: Format, type: Int, locale: Locale): String = when (type) {
        C.TRACK_TYPE_VIDEO -> buildString {
            if (format.height > 0) append("${format.height}p") else append("Video")
            if (format.bitrate > 0) append(" · ${format.bitrate / 1000} kbps")
        }
        else -> {
            val language = format.language
                ?.takeIf { it != C.LANGUAGE_UNDETERMINED }
                ?.let { Locale.forLanguageTag(it).getDisplayLanguage(locale) }
                ?.takeIf { it.isNotBlank() }
            listOfNotNull(language, format.label?.takeIf { it != language })
                .joinToString(" · ")
                .ifBlank { "Track ${format.id ?: ""}".trim() }
        }
    }
}
