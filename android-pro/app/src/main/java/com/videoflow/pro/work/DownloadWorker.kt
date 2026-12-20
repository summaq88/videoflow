package com.videoflow.pro.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.videoflow.pro.Graph
import com.videoflow.pro.R
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.ErrorKind
import com.videoflow.pro.core.Errors
import com.videoflow.pro.core.Platform
import com.videoflow.pro.core.Progress
import com.videoflow.pro.core.ProgressLine
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.DownloadItem
import com.videoflow.pro.engine.EngineException
import com.videoflow.pro.engine.StoppedException
import com.videoflow.pro.net.AllowedNetwork
import com.videoflow.pro.net.Transport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Runs one download as a long-running WorkManager job with a foreground notification, so it keeps going when the
 * app is minimised, the screen is off or the app is swiped away. WorkManager persists the job, re-runs it after a
 * reboot, and restarts it when the required connection returns. Partial files are kept, so each run resumes.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private sealed class Outcome {
        data class Done(val r: com.videoflow.pro.engine.Engine.DownloadResult) : Outcome()
        data object NetLost : Outcome()
        data object Stopped : Outcome()
        data class Error(val text: String) : Outcome()
    }

    private val id get() = inputData.getString(KEY_ID) ?: ""
    private val dao get() = Graph.dao
    @Volatile private var lastDb = 0L
    @Volatile private var storageFull = false

    private fun freeBytes(): Long = Graph.freeSpaceOverride ?: (Graph.engine.workDir(id).let { it.mkdirs(); it.usableSpace })
    @Volatile private var lastNotif = 0L
    private val progressScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wifiLock: WifiManager.WifiLock? = null

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val item = dao.get(id) ?: DownloadItem(id = id, url = "", platform = "OTHER", title = applicationContext.getString(R.string.app_name), format = "mp4", quality = "best")
        return fgInfo(item)
    }

    private fun fgInfo(item: DownloadItem) = if (Build.VERSION.SDK_INT >= 29)
        ForegroundInfo(Notifications.idFor(item.id), Notifications.progress(applicationContext, item), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    else ForegroundInfo(Notifications.idFor(item.id), Notifications.progress(applicationContext, item))

    private suspend fun foreground(item: DownloadItem) {
        try { setForeground(fgInfo(item)) } catch (e: Exception) {
            // Android 12+ may refuse to start a foreground service from the background (e.g. right after boot);
            // the job still runs, and WorkManager re-runs it if Android stops it.
            Log.w(TAG, "foreground not allowed now: ${e.message}")
            Notifications.showProgress(applicationContext, item)
        }
    }

    override suspend fun doWork(): Result {
        Graph.init(applicationContext)
        if (id.isEmpty()) return Result.failure()
        var item = dao.get(id) ?: return Result.success()
        if (!item.state.isActive) return Result.success()
        val settings = Graph.settings.get()
        Graph.policy.configure(settings.netMode, settings.allowRoaming)
        Slots.setMax(settings.maxConcurrent)
        if (settings.background) foreground(item)

        var acquired = false
        var infoRetries = 0
        try {
            if (!Slots.tryAcquire()) {
                dao.setState(id, DlState.QUEUED)
                Slots.acquire()
            }
            acquired = true
            while (true) {
                item = dao.get(id) ?: return Result.success()
                if (!item.state.isActive) return Result.success()

                val method = Graph.engine.downloadMethod(Platform.of(item.platform), item.infoMode, item.attempt)
                val viaCell = com.videoflow.pro.engine.Engine.isCell(method)
                if (viaCell) Graph.policy.acquireCell()
                val net = if (viaCell) Graph.policy.awaitCell(20_000) else Graph.policy.awaitAllowed(45_000)
                if (net == null && viaCell) {
                    Graph.policy.releaseCell()
                    DownloadLog.note(applicationContext, id, "mobile data is not available")
                    // Wi-Fi and mobile data mode: skip the mobile-data method and go on with the next one.
                    if (Graph.policy.autoCellFallback && item.attempt + 1 < minOf(CELL_ATTEMPTS, Graph.engine.youtubeMethods().size)) {
                        dao.update(item.copy(attempt = item.attempt + 1)); continue
                    }
                    fail(item, ErrorKind.NO_MOBILE_DATA, ""); return Result.success()
                }
                if (net == null) {
                    dao.setState(id, DlState.WAITING_NETWORK)
                    dao.get(id)?.let { Notifications.showProgress(applicationContext, it) }
                    // WorkManager starts this job again when a suitable connection is back.
                    return Result.retry()
                }
                holdWifi(net)
                dao.setState(id, DlState.DOWNLOADING)
                item = dao.get(id) ?: return Result.success()
                if (freeBytes() < MIN_FREE) {
                    if (viaCell) Graph.policy.releaseCell()
                    DownloadLog.note(applicationContext, id, "not enough free space (${freeBytes() / 1048576} MB free)")
                    fail(item, ErrorKind.STORAGE, ""); return Result.success()
                }
                // YouTube without saved video info: read it first with the fast parallel method race (every method is
                // tried two at a time and the first answer wins), instead of trying methods one by one inside the
                // download. This also ends a blocked or broken link with a clear error instead of a long wait at 0 %.
                if (item.attempt == 0 && Platform.of(item.platform) == Platform.YOUTUBE &&
                    (item.infoPath == null || !java.io.File(item.infoPath!!).exists())) {
                    DownloadLog.note(applicationContext, id, "reading video info")
                    val t0 = System.currentTimeMillis()
                    val r = try {
                        kotlin.Result.success(kotlinx.coroutines.withTimeout(INFO_TIMEOUT_MS) { Graph.engine.analyze(item.url, Platform.YOUTUBE, overMobile = viaCell) })
                    } catch (e: kotlinx.coroutines.TimeoutCancellationException) { kotlin.Result.failure(EngineException("ERROR: reading video info timed out after ${INFO_TIMEOUT_MS / 1000} s")) }
                    catch (e: EngineException) { kotlin.Result.failure(e) }
                    val info = r.getOrNull()
                    if (info == null) {
                        if (viaCell) Graph.policy.releaseCell()
                        val out = (r.exceptionOrNull() as? EngineException)?.output ?: ""
                        val kind = Errors.classify(out)
                        DownloadLog.note(applicationContext, id, "video info failed after ${(System.currentTimeMillis() - t0) / 1000} s: $kind – ${Errors.detail(out)}")
                        if ((kind == ErrorKind.NETWORK || kind == ErrorKind.TIMEOUT) && Graph.policy.allowed.value == null && !viaCell) {
                            dao.setState(id, DlState.WAITING_NETWORK); continue
                        }
                        if (kind.retryable && settings.autoRetry && infoRetries < 2) { infoRetries++; delay(5_000L * infoRetries); continue }
                        fail(item, kind, Errors.detail(out)); return Result.success()
                    }
                    DownloadLog.note(applicationContext, id, "video info ready in ${System.currentTimeMillis() - t0} ms (method ${info.mode}); selecting format")
                    dao.update(item.copy(infoMode = info.mode, infoPath = info.infoPath))
                    if (viaCell) Graph.policy.releaseCell()
                    continue  // start the download with the method (and network) that just worked
                }
                DownloadLog.note(applicationContext, id, "attempt ${item.attempt + 1}, quality ${item.quality} ${item.format}, method $method, network ${net.transport}")
                if (settings.background) foreground(item)

                val outcome = try { runOnce(item, net, settings.speedLimitKb, watchAllowed = !viaCell) } finally { if (viaCell) Graph.policy.releaseCell() }
                if (storageFull) {
                    DownloadLog.note(applicationContext, id, "stopped: the phone is running out of space (${freeBytes() / 1048576} MB free)")
                    Graph.engine.deleteWork(id)
                    fail(item, ErrorKind.STORAGE, ""); return Result.success()
                }
                when (val o = outcome) {
                    is Outcome.Done -> { finish(item, o.r); return Result.success() }
                    is Outcome.Stopped -> return Result.success()  // paused/cancelled by the user
                    is Outcome.NetLost -> {
                        Log.i(TAG, "$id: allowed network lost, waiting")
                        dao.setState(id, DlState.WAITING_NETWORK)
                        dao.get(id)?.let { Notifications.showProgress(applicationContext, it) }
                        releaseWifi()
                        continue
                    }
                    is Outcome.Error -> {
                        val kind = Errors.classify(o.text)
                        DownloadLog.note(applicationContext, id, "method ${item.attempt + 1} failed: $kind – ${Errors.detail(o.text)}")
                        o.text.lines().filter { it.contains("ERROR") || it.contains("WARNING") }.takeLast(6).forEach { DownloadLog.line(applicationContext, id, it) }
                        Log.w(TAG, "$id attempt ${item.attempt} failed: $kind ${Errors.detail(o.text)}")
                        if ((kind == ErrorKind.NETWORK || kind == ErrorKind.TIMEOUT) && Graph.policy.allowed.value == null) {
                            dao.setState(id, DlState.WAITING_NETWORK); continue
                        }
                        val platform = Platform.of(item.platform)
                        val maxAttempts = if (platform == Platform.YOUTUBE) maxOf(MAX_ATTEMPTS, Graph.engine.youtubeMethods().size) else MAX_ATTEMPTS
                        val canRetry = settings.autoRetry && item.attempt < maxAttempts
                        val switchMethod = platform == Platform.YOUTUBE && com.videoflow.pro.engine.Engine.isMethodProblem(kind)
                        if (switchMethod && kind == ErrorKind.BOT_CHECK) Graph.engine.updateAfterBlock()
                        if (canRetry && (kind.retryable || switchMethod)) {
                            val next = item.attempt + 1
                            dao.update(item.copy(attempt = next, state = DlState.DOWNLOADING, speedBps = 0))
                            if (!switchMethod || kind.retryable) delay((5_000L shl (next - 1)).coerceAtMost(60_000L))
                            continue
                        }
                        fail(item, kind, Errors.detail(o.text))
                        return Result.success()
                    }
                }
            }
        } catch (e: CancellationException) {
            // Stopped by WorkManager (constraints no longer met, Android limit) or by the user.
            withContext(NonCancellable) {
                Graph.engine.stop(id)
                val cur = dao.get(id)
                if (cur != null && (cur.state == DlState.DOWNLOADING || cur.state == DlState.PROCESSING || cur.state == DlState.QUEUED)) {
                    dao.setState(id, if (Graph.policy.allowed.value == null) DlState.WAITING_NETWORK else DlState.QUEUED)
                }
            }
            throw e
        } finally {
            if (acquired) Slots.release()
            releaseWifi()
            progressScope.cancel()
        }
    }

    private suspend fun runOnce(item: DownloadItem, net: AllowedNetwork, speedLimitKb: Int, watchAllowed: Boolean): Outcome = coroutineScope {
        var netLost = false
        val watch = launch {
            if (!watchAllowed) { kotlinx.coroutines.awaitCancellation() }
            // Stop yt-dlp the moment the allowed connection disappears (e.g. Wi-Fi off in Wi-Fi only mode).
            Graph.policy.allowed.first { it == null || it.network != net.network }
            netLost = true
            Graph.engine.stop(item.id)
        }
        try {
            val r = Graph.engine.download(
                id = item.id, url = item.url, platform = Platform.of(item.platform),
                choice = Choice(item.format, item.quality), attempt = item.attempt,
                infoMode = item.infoMode, infoPath = item.infoPath, speedLimitKb = speedLimitKb,
                subtitles = item.subtitles, onLine = { p, eta, line -> onProgress(item, p, eta, line) },
            )
            watch.cancel()
            Outcome.Done(r)
        } catch (e: StoppedException) {
            watch.cancel()
            val cur = dao.get(item.id)
            if (netLost) Outcome.NetLost else if (cur == null || !cur.state.isActive) Outcome.Stopped else Outcome.NetLost
        } catch (e: EngineException) {
            watch.cancel()
            if (netLost) Outcome.NetLost else Outcome.Error(e.output)
        }
    }

    private fun onProgress(item: DownloadItem, p: Float, eta: Long, line: String) {
        val pl = Progress.parse(line)
        if (pl.phase != ProgressLine.Phase.DOWNLOAD || line.contains("Destination")) DownloadLog.line(applicationContext, item.id, line)
        val now = System.currentTimeMillis()
        val processing = pl.phase == ProgressLine.Phase.PROCESSING
        if (!processing && pl.phase != ProgressLine.Phase.DOWNLOAD) return
        if (!processing && now - lastDb < 500) return
        lastDb = now
        val frac = ((pl.percent ?: p) / 100f).coerceIn(0f, 1f)
        val state = if (processing) DlState.PROCESSING else DlState.DOWNLOADING
        val speed = pl.speedBps ?: 0
        val etaS = pl.etaSec ?: eta
        val total = pl.totalBytes ?: 0
        // Stop before the phone fills up: what is left to download must fit, with a small margin.
        if (!processing && total > 0 && !storageFull) {
            val left = (total * (1f - frac)).toLong()
            if (freeBytes() < left + 5_000_000L) { storageFull = true; Graph.engine.stop(item.id); return }
        }
        progressScope.launch {
            dao.progress(item.id, frac, speed, etaS, total, state)
            if (now - lastNotif > 1000 || processing) {
                lastNotif = now
                dao.get(item.id)?.let { if (it.state.isActive) Notifications.showProgress(applicationContext, it) }
            }
        }
    }

    private suspend fun finish(item: DownloadItem, r: com.videoflow.pro.engine.Engine.DownloadResult) {
        dao.setState(item.id, DlState.PROCESSING)
        val s = Graph.settings.get()
        var title = item.title
        // Queued without analysis (e.g. while offline): take the real title from yt-dlp's info file.
        if (title == item.url) {
            Graph.engine.workDir(item.id).listFiles()?.firstOrNull { it.name.endsWith(".info.json") }?.let {
                try { title = JSONObject(it.readText()).optString("title").ifEmpty { title } } catch (_: Exception) { }
            }
        }
        val ext = r.main.name.substringAfterLast('.', "mp4")
        val label = if (item.quality.toIntOrNull() != null && r.height > 0) " ${r.height}p" else ""
        DownloadLog.note(applicationContext, item.id, "saving file")
        val published = withContext(Dispatchers.IO) {
            Graph.publisher.publish(r.main, "$title$label.$ext", s.location, s.customTreeUri)
        }
        val extras = r.files.drop(1).mapNotNull { f ->
            try { withContext(Dispatchers.IO) { Graph.publisher.publish(f, "$title$label." + f.name.substringAfterLast('.'), s.location, s.customTreeUri).uri.toString() } } catch (e: Exception) { null }
        }
        val thumb = item.thumbPath ?: Graph.thumbs.fetch(item.thumbnailUrl)?.absolutePath
        // Resolution from the file itself (yt-dlp's info is missing for direct links and wrong for audio).
        var w = 0; var h = 0
        if (published.mime.startsWith("video/")) try {
            val mmr = android.media.MediaMetadataRetriever()
            mmr.setDataSource(applicationContext, published.uri)
            w = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: r.width
            h = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: r.height
            val rot = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            mmr.release()
        } catch (e: Exception) { w = r.width; h = r.height }
        val done = (dao.get(item.id) ?: item).copy(
            title = title, state = DlState.COMPLETED, progress = 1f, speedBps = 0, etaSec = -1,
            fileUri = published.uri.toString(), fileName = published.name, mime = published.mime, location = published.location,
            fileSize = published.size, width = w, height = h, extraUris = extras.joinToString("\n").ifEmpty { null },
            finishedAt = System.currentTimeMillis(), error = null, errorDetail = null, thumbPath = thumb,
        )
        dao.update(done)
        Graph.engine.deleteWork(item.id)
        Notifications.cancel(applicationContext, item.id)
        if (s.notifyComplete) Notifications.done(applicationContext, done)
        Log.i(TAG, "${item.id} done: ${published.name} ${published.size} bytes")
    }

    private suspend fun fail(item: DownloadItem, kind: ErrorKind, detail: String) {
        val cur = dao.get(item.id) ?: return
        val f = cur.copy(state = DlState.FAILED, error = kind.name, errorDetail = detail, speedBps = 0, etaSec = -1)
        dao.update(f)
        Notifications.cancel(applicationContext, item.id)
        if (Graph.settings.get().notifyFailed) Notifications.failed(applicationContext, f, detail.ifEmpty { kind.name })
    }

    private fun holdWifi(net: AllowedNetwork) {
        if (net.transport != Transport.WIFI || wifiLock != null) return
        try {
            val wm = applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION")
            wifiLock = wm.createWifiLock(if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_HIGH_PERF else WifiManager.WIFI_MODE_FULL, "VideoFlow:$id").apply { setReferenceCounted(false); acquire() }
        } catch (_: Exception) { }
    }

    private fun releaseWifi() { try { wifiLock?.release() } catch (_: Exception) { }; wifiLock = null }

    companion object {
        private const val CELL_ATTEMPTS = 8
        private const val MIN_FREE = 30_000_000L
        private const val INFO_TIMEOUT_MS = 150_000L
        const val KEY_ID = "id"
        const val TAG = "VFWorker"
        const val MAX_ATTEMPTS = 4
    }
}
