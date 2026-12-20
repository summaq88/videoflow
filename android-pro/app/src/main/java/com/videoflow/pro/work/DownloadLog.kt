package com.videoflow.pro.work

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Per-download log of yt-dlp's output (kept small) plus the latest step, shown on the card while it's at 0 %. */
object DownloadLog {
    private val fmt = ThreadLocal.withInitial { java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US) }
    private val _live = MutableStateFlow<Map<String, String>>(emptyMap())
    val live: StateFlow<Map<String, String>> = _live

    private fun file(ctx: Context, id: String) = File(File(ctx.filesDir, "logs").apply { mkdirs() }, "$id.txt")

    @Synchronized fun line(ctx: Context, id: String, line: String) {
        val l = line.trim(); if (l.isEmpty()) return
        val f = file(ctx, id)
        if (f.length() > 200_000) { val keep = f.readText().takeLast(100_000); f.writeText(keep) }
        f.appendText(fmt.get()!!.format(java.util.Date()) + " " + l + "\n")
        if (!l.startsWith("[download]") || l.contains("Destination") || l.contains("Retrying") || l.contains("error", true))
            _live.value = _live.value + (id to l.take(140))
    }

    fun note(ctx: Context, id: String, text: String) {
        line(ctx, id, "[VideoFlow] $text")
        DiagLog.log("dl " + id.take(8), text)
    }

    fun clearLive(id: String) { _live.value = _live.value - id }

    fun read(ctx: Context, id: String): String = file(ctx, id).takeIf { it.exists() }?.readText()?.takeLast(20_000) ?: ""

    fun delete(ctx: Context, id: String) { file(ctx, id).delete(); clearLive(id) }
}
