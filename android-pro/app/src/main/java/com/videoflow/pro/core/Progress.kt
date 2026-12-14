package com.videoflow.pro.core

/** Parses yt-dlp's "[download]  45.3% of ~ 12.34MiB at  2.10MiB/s ETA 00:12" lines. */
data class ProgressLine(val percent: Float?, val totalBytes: Long?, val speedBps: Long?, val etaSec: Long?, val phase: Phase) {
    enum class Phase { DOWNLOAD, PROCESSING, OTHER }
}

/** Keeps numbers + units ("4.8 MB", "250 KB/s") in one piece inside right-to-left (Arabic) text. */
fun bidiJoin(parts: List<String>, sep: String = " · "): String = parts.filter { it.isNotBlank() }.joinToString(sep) { "\u2068$it\u2069" }

object Progress {
    private val PCT = Regex("""\[download\]\s+([\d.]+)%""")
    private val TOTAL = Regex("""of\s+~?\s*([\d.]+)\s*([KMGT]?i?B)""")
    private val SPEED = Regex("""at\s+([\d.]+)\s*([KMGT]?i?B)/s""")
    private val ETA = Regex("""ETA\s+(?:(\d+):)?(\d+):(\d+)""")
    private val PROC = Regex("""^\[(Merger|ExtractAudio|VideoConvertor|VideoRemuxer|FixupM3u8|FixupM4a|FixupTimestamp|FixupDuplicateMoov|Metadata|EmbedSubtitle|SubtitlesConvertor|MoveFiles)\]""")

    fun bytes(num: String, unit: String): Long? {
        val n = num.toDoubleOrNull() ?: return null
        val mul = when (unit.uppercase()) {
            "B" -> 1.0
            "KIB" -> 1024.0; "KB" -> 1000.0
            "MIB" -> 1024.0 * 1024; "MB" -> 1e6
            "GIB" -> 1024.0 * 1024 * 1024; "GB" -> 1e9
            "TIB" -> 1024.0 * 1024 * 1024 * 1024; "TB" -> 1e12
            else -> return null
        }
        return (n * mul).toLong()
    }

    fun parse(line: String): ProgressLine {
        val l = line.trim()
        if (PROC.containsMatchIn(l)) return ProgressLine(null, null, null, null, ProgressLine.Phase.PROCESSING)
        val pct = PCT.find(l)?.groupValues?.get(1)?.toFloatOrNull() ?: return ProgressLine(null, null, null, null, ProgressLine.Phase.OTHER)
        val total = TOTAL.find(l)?.let { bytes(it.groupValues[1], it.groupValues[2]) }
        val speed = SPEED.find(l)?.let { bytes(it.groupValues[1], it.groupValues[2]) }
        val eta = ETA.find(l)?.let {
            val h = it.groupValues[1].toLongOrNull() ?: 0L
            h * 3600 + it.groupValues[2].toLong() * 60 + it.groupValues[3].toLong()
        }
        return ProgressLine(pct, total, speed, eta, ProgressLine.Phase.DOWNLOAD)
    }

    fun humanBytes(b: Long?): String {
        if (b == null || b <= 0) return ""
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var v = b.toDouble(); var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        return if (i == 0) "$b B" else String.format(java.util.Locale.US, if (v >= 100) "%.0f %s" else "%.1f %s", v, units[i])
    }

    fun humanDuration(sec: Long?): String {
        if (sec == null || sec < 0) return ""
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s) else String.format(java.util.Locale.US, "%d:%02d", m, s)
    }
}
