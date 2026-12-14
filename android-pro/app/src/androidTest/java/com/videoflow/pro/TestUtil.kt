package com.videoflow.pro

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.LinkResult
import com.videoflow.pro.core.Links
import com.videoflow.pro.data.AppSettings
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.DownloadItem
import com.videoflow.pro.work.EnqueueResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object T {
    const val TAG = "VFTest"
    const val SMALL = "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/Big_Buck_Bunny_360_10s_1MB.mp4"
    const val MEDIUM = "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/720/Big_Buck_Bunny_720_10s_5MB.mp4"
    const val LARGE = "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/1080/Big_Buck_Bunny_1080_10s_10MB.mp4"

    val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    fun shell(cmd: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }.also { Log.i(TAG, "$ $cmd -> ${it.take(300)}") }
    }

    fun wifi(on: Boolean) { shell("svc wifi " + if (on) "enable" else "disable") }
    fun data(on: Boolean) { shell("svc data " + if (on) "enable" else "disable") }

    suspend fun waitUntil(timeoutMs: Long, stepMs: Long = 500, what: String = "", cond: suspend () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (cond()) return true; delay(stepMs) }
        Log.w(TAG, "timeout waiting for $what")
        return false
    }

    suspend fun settings(f: (AppSettings) -> AppSettings) {
        Graph.settings.update(f)
        val s = Graph.settings.get()
        Graph.policy.configure(s.netMode, s.allowRoaming)
        com.videoflow.pro.work.Slots.setMax(s.maxConcurrent)
    }

    suspend fun baseline() {
        wifi(true); data(true)
        settings { AppSettings().copy(askBeforeDownload = false, skipDuplicates = false, netMode = com.videoflow.pro.data.NetMode.ANY, speedLimitKb = 0) }
        for (it in Graph.dao.all()) if (it.state.isActive || it.state == DlState.PAUSED) Graph.repo.cancel(it.id)
        waitUntil(20_000, what = "network after baseline") { Graph.policy.allowed.value != null }
    }

    suspend fun enqueueDirect(url: String, analyze: Boolean = true): DownloadItem {
        val ok = Links.parse(url) as LinkResult.Ok
        val info = if (analyze) Graph.engine.analyze(ok.url, ok.platform) else null
        val r = Graph.repo.enqueue(ok.url, ok.platform, Choice("mp4", "best"), info, force = true)
        return (r as EnqueueResult.Added).item
    }

    suspend fun item(id: String) = Graph.dao.get(id)

    suspend fun waitState(id: String, timeoutMs: Long, vararg states: DlState): DownloadItem? {
        var last: DownloadItem? = null
        waitUntil(timeoutMs, what = "state ${states.toList()}") { last = item(id); last?.state in states }
        return last
    }

    /** Checks the published file: exists in MediaStore, size and playable duration. */
    fun verifyMedia(uri: Uri, minBytes: Long): Pair<Long, Long> {
        val size = ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)!!.use { c -> c.moveToFirst(); c.getLong(0) }
        check(size >= minBytes) { "file too small: $size" }
        val mmr = MediaMetadataRetriever()
        mmr.setDataSource(ctx, uri)
        val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        mmr.release()
        check(dur > 1000) { "not playable, duration=$dur" }
        return size to dur
    }

    fun relPath(uri: Uri): String? = ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }

    // ---------- report & screenshots (pulled by CI from Android/data/<pkg>/files) ----------
    private val reportDir get() = File(ctx.getExternalFilesDir(null), "reports").apply { mkdirs() }
    private val shotDir get() = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }

    @Synchronized fun report(test: String, status: String, detail: String) {
        val f = File(reportDir, "results.json")
        val arr = if (f.exists()) JSONArray(f.readText()) else JSONArray()
        arr.put(JSONObject().put("test", test).put("status", status).put("detail", detail).put("device", android.os.Build.MODEL).put("time", System.currentTimeMillis()))
        f.writeText(arr.toString(1))
        Log.i(TAG, "REPORT $test $status $detail")
    }

    fun screenshot(name: String) {
        runBlocking { delay(700) }
        val bmp: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(shotDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
