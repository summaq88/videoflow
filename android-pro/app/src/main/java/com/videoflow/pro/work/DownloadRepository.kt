package com.videoflow.pro.work

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.videoflow.pro.Graph
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.Links
import com.videoflow.pro.core.Platform
import com.videoflow.pro.data.AppSettings
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.DownloadItem
import com.videoflow.pro.data.NetMode
import com.videoflow.pro.engine.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Limits how many downloads run at the same time ("Maximum simultaneous downloads"). */
object Slots {
    private val running = MutableStateFlow(0)
    private val max = MutableStateFlow(2)
    fun setMax(n: Int) { max.value = n.coerceIn(1, 5) }
    @Synchronized fun tryAcquire(): Boolean = if (running.value < max.value) { running.value++; true } else false
    suspend fun acquire() {
        while (!tryAcquire()) combine(running, max) { r, m -> r < m }.first { it }
    }
    @Synchronized fun release() { running.value = (running.value - 1).coerceAtLeast(0) }
}

sealed class EnqueueResult {
    data class Added(val item: DownloadItem) : EnqueueResult()
    data class AlreadyActive(val item: DownloadItem) : EnqueueResult()
    data class AlreadyDone(val item: DownloadItem) : EnqueueResult()
}

class DownloadRepository(private val context: Context) {
    private val dao get() = Graph.dao
    private val wm get() = WorkManager.getInstance(context)

    val all: Flow<List<DownloadItem>> get() = dao.observeAll()

    private fun workName(id: String) = "dl-$id"

    fun constraintsFor(s: AppSettings): Constraints {
        val type = when (s.netMode) {
            NetMode.WIFI_ONLY -> NetworkType.UNMETERED
            NetMode.MOBILE_ONLY -> NetworkType.CONNECTED          // the proxy enforces "cellular only"
            NetMode.ANY -> if (s.allowRoaming) NetworkType.CONNECTED else NetworkType.NOT_ROAMING
        }
        return Constraints.Builder().setRequiredNetworkType(type).setRequiresStorageNotLow(true).build()
    }

    suspend fun schedule(id: String, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        val s = Graph.settings.get()
        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_ID to id))
            .setConstraints(constraintsFor(s))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        wm.enqueueUniqueWork(workName(id), policy, req)
    }

    /** Duplicate check: same link + format + quality already downloading, or finished with the file still present. */
    suspend fun findDuplicate(url: String, choice: Choice): EnqueueResult? {
        val same = dao.findSame(url, choice.format, choice.quality) ?: return null
        if (same.state.isActive || same.state == DlState.PAUSED) return EnqueueResult.AlreadyActive(same)
        if (same.state == DlState.COMPLETED) {
            val ok = same.fileUri?.let { Graph.publisher.exists(Uri.parse(it)) } == true
            if (ok) return EnqueueResult.AlreadyDone(same)
            dao.delete(same.id) // file was deleted outside the app: forget it
        }
        return null
    }

    suspend fun enqueue(url: String, platform: Platform, choice: Choice, info: VideoInfo?, force: Boolean = false, modeOverride: String? = null): EnqueueResult {
        val s = Graph.settings.get()
        findDuplicate(url, choice)?.let {
            if (it is EnqueueResult.AlreadyActive) return it
            if (it is EnqueueResult.AlreadyDone && !force && s.skipDuplicates) return it
        }
        val item = DownloadItem(
            id = UUID.randomUUID().toString(), url = url, platform = platform.name,
            title = info?.title ?: url, uploader = info?.uploader, durationSec = info?.durationSec,
            thumbnailUrl = info?.thumbnail, format = choice.format, quality = choice.quality,
            subtitles = s.subtitles && !choice.isAudio, state = DlState.QUEUED,
            infoMode = modeOverride ?: info?.mode ?: "asl@4", infoPath = if (modeOverride != null) null else info?.infoPath, videoId = info?.id,
            totalBytes = info?.approxBytes ?: 0,
        )
        dao.insert(item)
        schedule(item.id)
        Graph.scope.launch {
            Graph.thumbs.fetch(item.thumbnailUrl)?.let { f -> dao.get(item.id)?.let { dao.update(it.copy(thumbPath = f.absolutePath)) } }
        }
        return EnqueueResult.Added(item)
    }

    suspend fun pause(id: String, reason: String? = null) {
        val it = dao.get(id) ?: return
        if (!it.state.isActive) return
        dao.update(it.copy(state = DlState.PAUSED, speedBps = 0, etaSec = -1, error = reason))
        wm.cancelUniqueWork(workName(id))
        Graph.engine.stop(id)
        Notifications.cancel(context, id)
    }

    suspend fun resume(id: String) {
        val it = dao.get(id) ?: return
        if (it.state != DlState.PAUSED) return
        dao.update(it.copy(state = DlState.QUEUED, error = null, errorDetail = null))
        schedule(id)
    }

    suspend fun retry(id: String) {
        val it = dao.get(id) ?: return
        if (it.state != DlState.FAILED) return
        dao.update(it.copy(state = DlState.QUEUED, error = null, errorDetail = null, attempt = 0, progress = 0f))
        schedule(id)
    }

    /** Retries a download over mobile data (asked for by the user after YouTube blocked their Wi-Fi). */
    suspend fun retryOverMobile(id: String) {
        val it = dao.get(id) ?: return
        if (it.state != DlState.FAILED) return
        dao.update(it.copy(state = DlState.QUEUED, error = null, errorDetail = null, attempt = 0, progress = 0f, infoMode = "asl@4c", infoPath = null))
        com.videoflow.pro.work.DownloadLog.note(context, id, "user chose: download over mobile data")
        schedule(id)
    }

    /** Stops a download and removes it with its partial files. */
    suspend fun cancel(id: String) {
        dao.delete(id)
        DownloadLog.delete(context, id)
        wm.cancelUniqueWork(workName(id))
        Graph.engine.stop(id)
        Notifications.cancel(context, id)
        Graph.scope.launch { delay(1500); Graph.engine.deleteWork(id) }
    }

    suspend fun remove(id: String, deleteFile: Boolean) {
        val it = dao.get(id) ?: return
        if (it.state.isActive || it.state == DlState.PAUSED) { cancel(id); return }
        if (deleteFile) {
            it.fileUri?.let { u -> Graph.publisher.delete(Uri.parse(u)) }
            it.extraUris?.lines()?.filter { l -> l.isNotBlank() }?.forEach { u -> Graph.publisher.delete(Uri.parse(u)) }
        }
        dao.delete(id)
        Graph.engine.deleteWork(id)
        Notifications.cancel(context, id)
    }

    suspend fun rename(id: String, newName: String): Boolean {
        val it = dao.get(id) ?: return false
        val uri = it.fileUri?.let { Uri.parse(it) } ?: return false
        val n = withContext(Dispatchers.IO) { Graph.publisher.rename(uri, newName) } ?: return false
        dao.update(it.copy(fileName = n, title = newName))
        return true
    }

    suspend fun clearHistory() = dao.clearHistory()

    /** After settings change: queued/waiting downloads get the new network constraints. */
    suspend fun rescheduleWaiting() {
        for (it in dao.all()) if (it.state == DlState.QUEUED || it.state == DlState.WAITING_NETWORK) schedule(it.id)
    }

    /** On app start: make sure every unfinished download has its work scheduled (e.g. after an app update). */
    suspend fun reconcile() {
        for (it in dao.all()) {
            if (!it.state.isActive) continue
            val infos = try { wm.getWorkInfosForUniqueWork(workName(it.id)).get() } catch (e: Exception) { emptyList() }
            val alive = infos.any { w -> !w.state.isFinished }
            if (!alive) {
                Log.i(TAG, "re-scheduling ${it.id}")
                schedule(it.id, ExistingWorkPolicy.KEEP)
            }
        }
    }

    /** "Background downloading" off: pause while the app is in the background, resume when it returns. */
    suspend fun pauseAllForBackground() {
        for (it in dao.all()) if (it.state.isActive) pause(it.id, REASON_BACKGROUND)
    }

    suspend fun resumeBackgroundPaused() {
        for (it in dao.all()) if (it.state == DlState.PAUSED && it.error == REASON_BACKGROUND) resume(it.id)
    }

    fun workStates(id: String): List<WorkInfo.State> =
        try { wm.getWorkInfosForUniqueWork(workName(id)).get().map { it.state } } catch (e: Exception) { emptyList() }

    /** Follows facebook.com/share/… and fb.watch links to the real post using the phone's own sign-in, if any. */
    suspend fun resolveShortLink(url: String): String = withContext(Dispatchers.IO) {
        if (!Links.isFacebookShortLink(url)) return@withContext url
        var cur = url
        val cookie = Graph.accounts.cookieHeaderFor(Platform.FACEBOOK)
        repeat(6) {
            if (!Links.isFacebookShortLink(cur)) return@withContext cur
            val c = Graph.proxy.openConnection(cur) ?: return@withContext cur
            try {
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", MOBILE_UA)
                c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                if (cookie != null) c.setRequestProperty("Cookie", cookie)
                val code = c.responseCode
                val loc = c.getHeaderField("Location")
                if (code in 300..399 && loc != null) {
                    var next = java.net.URL(java.net.URL(cur), loc).toString()
                    if (next.contains("/login") || next.contains("/checkpoint")) {
                        next = Regex("""[?&]next=([^&]+)""").find(next)?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") } ?: return@withContext cur
                    }
                    cur = next
                } else if (code == 200) {
                    val html = c.inputStream.bufferedReader().use { r -> val cb = CharArray(600_000); val n = r.read(cb); if (n > 0) String(cb, 0, n) else "" }
                    val m = Regex("""<link rel="canonical" href="([^"]+)"|property="og:url" content="([^"]+)"""").find(html)
                    val found = m?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.replace("&amp;", "&")
                    return@withContext if (found != null && !Links.isFacebookShortLink(found)) found else cur
                } else return@withContext cur
            } catch (e: Exception) { return@withContext cur } finally { c.disconnect() }
        }
        cur
    }

    companion object {
        const val TAG = "VFRepo"
        const val REASON_BACKGROUND = "BACKGROUND"
        private const val MOBILE_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"
    }
}
