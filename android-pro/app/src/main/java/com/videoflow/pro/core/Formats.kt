package com.videoflow.pro.core

/** What the user wants: container + quality. Quality "best", a height such as "1080", or "audio". */
data class Choice(val format: String, val quality: String) {
    val isAudio get() = format == "mp3" || format == "m4a" || quality == "audio"
}

object Formats {
    val VIDEO_FORMATS = listOf("mp4", "webm")
    val AUDIO_FORMATS = listOf("mp3", "m4a")
    val ALL_FORMATS = VIDEO_FORMATS + AUDIO_FORMATS
    val QUALITIES = listOf("best", "2160", "1440", "1080", "720", "480", "360", "audio")

    fun label(quality: String): String = when (quality) {
        "best" -> "Best"
        "audio" -> "Audio"
        else -> quality.toIntOrNull()?.let { heightLabel(it) } ?: quality
    }

    fun heightLabel(h: Int): String = when {
        h >= 4320 -> "8K"
        h >= 2160 -> "4K"
        h >= 1440 -> "1440p"
        else -> "${h}p"
    }

    /**
     * Picks what to actually ask for when the default quality isn't available:
     * the highest available height not above the wish, otherwise the lowest available.
     */
    fun resolveQuality(wish: String, available: List<Int>): String {
        if (wish == "best" || wish == "audio") return wish
        val h = wish.toIntOrNull() ?: return "best"
        if (available.isEmpty()) return "best"
        val below = available.filter { it <= h }
        return (below.maxOrNull() ?: available.minOrNull()!!).toString()
    }

    /** yt-dlp format selector for a choice. [singleFile] = last-resort pre-merged format. */
    fun selector(choice: Choice, singleFile: Boolean = false): String {
        if (choice.isAudio) {
            return if (choice.format == "m4a") "ba[ext=m4a]/ba[acodec^=mp4a]/ba/b" else "ba/b"
        }
        val h = choice.quality.toIntOrNull()
        val hf = if (h != null) "[height<=$h]" else ""
        if (singleFile) return "b$hf[ext=${choice.format}]/b$hf/18/b"
        return when (choice.format) {
            "webm" -> "bv*$hf[ext=webm]+ba[ext=webm]/bv*$hf+ba/b$hf/b"
            else -> "bv*$hf[ext=mp4]+ba[ext=m4a]/bv*$hf[vcodec^=avc]+ba/bv*$hf+ba/b$hf[ext=mp4]/b$hf/b"
        }
    }

    /** Extra yt-dlp options for the container. */
    fun containerOptions(choice: Choice): List<Pair<String, String?>> = when {
        choice.format == "mp3" -> listOf("-x" to null, "--audio-format" to "mp3", "--audio-quality" to "0")
        choice.format == "m4a" -> listOf("-x" to null, "--audio-format" to "m4a")
        choice.format == "webm" -> listOf("--merge-output-format" to "webm/mkv")
        else -> listOf("--merge-output-format" to "mp4/mkv")
    }

    fun mimeOf(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "3gp" -> "video/3gpp"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus", "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "srt" -> "application/x-subrip"
            "vtt" -> "text/vtt"
            else -> "application/octet-stream"
        }
    }

    /** Safe display/file name: no path separators, control or reserved characters. */
    fun safeFileName(name: String, maxLen: Int = 120): String {
        val cleaned = name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").replace(Regex("""\s+"""), " ").trim().trim('.')
        val ext = cleaned.substringAfterLast('.', "")
        val base = if (ext.isNotEmpty() && ext.length <= 5) cleaned.dropLast(ext.length + 1) else cleaned
        val b = base.take(maxLen).trim().ifEmpty { "video" }
        return if (ext.isNotEmpty() && ext.length <= 5) "$b.$ext" else b
    }
}
