package com.videoflow.pro.engine

import android.content.Context
import android.util.Log
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.Formats
import com.videoflow.pro.core.Platform
import com.videoflow.pro.net.LocalProxy
import com.videoflow.pro.net.NetworkPolicy
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class VideoInfo(
    val url: String,
    val platform: Platform,
    val id: String?,
    val title: String,
    val uploader: String?,
    val durationSec: Long?,
    val thumbnail: String?,
    val heights: List<Int>,
    val hasAudio: Boolean,
    val hasVideo: Boolean,
    val isLive: Boolean,
    val extractor: String?,
    val infoPath: String?,
    val mode: String,
    val approxBytes: Long?,
)

class EngineException(val output: String, cause: Throwable? = null) : Exception(output, cause)

/** yt-dlp was stopped from outside (pause, cancel, network change) – not an error. */
class StoppedException : Exception("stopped")

/**
 * yt-dlp + Python + FFmpeg running on the phone (youtubedl-android), plus QuickJS for YouTube's JavaScript challenge.
 * All yt-dlp network traffic goes through [LocalProxy], so it follows the Wi-Fi / mobile data setting.
 */
class Engine(
    private val context: Context,
    private val policy: NetworkPolicy,
    private val proxy: LocalProxy,
    private val accounts: Accounts,
) {
    enum class Status { STARTING, READY, FAILED }

    private val _status = MutableStateFlow(Status.STARTING)
    val status: StateFlow<Status> = _status
    @Volatile var initError: String? = null; private set
    private val ready = CompletableDeferred<Boolean>()
    private val exec = Executors.newSingleThreadExecutor()
    @Volatile private var updating = false

    fun start() {
        exec.execute {
            try {
                YoutubeDL.getInstance().init(context)
                FFmpeg.getInstance().init(context)
                _status.value = Status.READY
                ready.complete(true)
            } catch (e: Throwable) {
                Log.e(TAG, "init failed", e)
                initError = e.message ?: e.javaClass.simpleName
                _status.value = Status.FAILED
                ready.complete(false)
            }
        }
    }

    suspend fun awaitReady(): Boolean = ready.await()

    @Volatile private var cachedVersion: String? = null

    /** yt-dlp version (blocking – call off the main thread). */
    fun version(): String {
        cachedVersion?.let { return it }
        val v = try { YoutubeDL.getInstance().versionName(context) ?: "" } catch (e: Throwable) { "" }
        val r = v.ifBlank {
            try {
                if (_status.value != Status.READY) "" else {
                    val req = YoutubeDLRequest(emptyList<String>()); req.addOption("--version")
                    (YoutubeDL.getInstance().execute(req, "version-" + System.nanoTime(), null).out ?: "").trim().lines().lastOrNull() ?: ""
                }
            } catch (e: Throwable) { Log.w(TAG, "version: ${e.message}"); "" }
        }
        if (r.isNotBlank()) cachedVersion = r
        return r
    }

    fun clearVersionCache() { cachedVersion = null }

    private fun jsRuntime(): String? {
        val f = File(context.applicationInfo.nativeLibraryDir, "libqjs.so")
        return if (f.exists()) f.absolutePath else null
    }

    fun hasJsRuntime() = jsRuntime() != null

    /**
     * Options shared by every run. A YouTube method is "<clients>@<4|6>":
     *  asl / and / vr – android_sdkless / android / android_vr clients (no JavaScript needed)
     *  def  – yt-dlp's own default clients, without a JavaScript runtime
     *  tv   – TV / web clients with QuickJS (slow on phones; last resort)
     *  @4 / @6 – connect over IPv4 first or IPv6 first
     */
    private fun common(req: YoutubeDLRequest, mode: String, platform: Platform, cookieFile: File?) {
        val m = normalizeMode(mode)
        val family = if (platform == Platform.YOUTUBE && m.contains("@6")) LocalProxy.Family.V6 else LocalProxy.Family.V4
        req.addOption("--proxy", proxy.url(family, cell = isCell(m)))
        req.addOption("--cache-dir", File(context.cacheDir, "yt-dlp").absolutePath)
        req.addOption("--socket-timeout", "15")
        req.addOption("--no-playlist")
        req.addOption("--no-color")
        if (cookieFile != null) req.addOption("--cookies", cookieFile.absolutePath)
        if (platform != Platform.YOUTUBE) return
        when (m.substringBefore('@')) {
            // Clients that need no JavaScript (QuickJS proved too slow / unreliable for YouTube's challenge on phones).
            // skip=hls,translated_subs: fewer requests (HLS manifests and translated captions are not used).
            // player_skip=webpage,configs: android_sdkless talks to the API directly, saving a ~1 MB page download.
            "asl" -> req.addOption("--extractor-args", "youtube:player_client=android_sdkless;player_skip=webpage,configs;skip=hls,translated_subs")
            "and" -> req.addOption("--extractor-args", "youtube:player_client=android;skip=hls,translated_subs")
            "vr" -> req.addOption("--extractor-args", "youtube:player_client=android_vr;skip=hls,translated_subs")
            "def" -> req.addOption("--extractor-args", "youtube:skip=hls,translated_subs") // yt-dlp's defaults, no JS runtime
            "tv" -> { // last resort: web/TV clients with QuickJS solving the challenge
                jsRuntime()?.let { req.addOption("--js-runtimes", "quickjs:$it") }
                req.addOption("--remote-components", "ejs:github")
                req.addOption("--extractor-args", "youtube:player_client=tv,web_safari,web_embedded,mweb")
            }
        }
    }

    /** True when the allowed network has a global IPv6 address (otherwise the @6 methods would just repeat @4). */
    private fun hasIpv6(): Boolean = try {
        val net = policy.allowed.value?.network
        val lp = net?.let { context.getSystemService(android.net.ConnectivityManager::class.java).getLinkProperties(it) }
        lp?.linkAddresses?.any { it.address is java.net.Inet6Address && !it.address.isLinkLocalAddress && !it.address.isSiteLocalAddress } == true
    } catch (_: Exception) { false }

    /** YouTube methods in the order they are tried. */
    fun youtubeMethods(): List<String> = methodOrder(hasIpv6(), cell = policy.autoCellFallback)

    /** The method a download attempt uses. A download the user moved to mobile data stays on mobile data. */
    fun downloadMethod(platform: Platform, infoMode: String, attempt: Int): String {
        if (platform != Platform.YOUTUBE) return "def@4"
        val start = normalizeMode(infoMode)
        val order = if (isCell(start) && !policy.autoCellFallback) CELL_ORDER else youtubeMethods()
        return nextMethod(order, start, attempt)
    }

    /** Updates yt-dlp after a YouTube block, at most once every 2 hours. */
    suspend fun updateAfterBlock(): Boolean {
        val prefs = context.getSharedPreferences("engine", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("lastUpdate", 0) < 2 * 3600_000L) return false
        return try { Log.i(TAG, "blocked by YouTube – updating yt-dlp: " + update(force = true)); true } catch (e: Exception) { false }
    }

    private suspend fun waitUpdate() { var i = 0; while (updating && i++ < 400) kotlinx.coroutines.delay(100) }

    /** Runs yt-dlp; cancellation of the coroutine kills the process. */
    private suspend fun run(req: YoutubeDLRequest, pid: String, timeoutSec: Long?, onLine0: ((Float, Long, String) -> Unit)?, stallSec: Long? = null): String =
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { cont ->
                val timedOut = AtomicBoolean(false)
                val forbidden = AtomicBoolean(false)
                val killer = if (timeoutSec != null || stallSec != null) java.util.concurrent.Executors.newSingleThreadScheduledExecutor() else null
                val kill = { timedOut.set(true); try { YoutubeDL.getInstance().destroyProcessById(pid) } catch (_: Throwable) { } }
                if (timeoutSec != null) killer!!.schedule({ kill() }, timeoutSec, TimeUnit.SECONDS)
                // Stall watchdog: no output for stallSec before the download reaches 100 % → stop, so another method can run.
                val last = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
                val finishing = AtomicBoolean(false)
                if (stallSec != null) killer!!.scheduleWithFixedDelay({
                    if (!finishing.get() && System.currentTimeMillis() - last.get() > stallSec * 1000) { Log.w(TAG, "$pid stalled ${stallSec}s – stopping"); kill() }
                }, 15, 15, TimeUnit.SECONDS)
                val bestPct = java.util.concurrent.atomic.AtomicReference(-1f)
                val onLine: ((Float, Long, String) -> Unit)? = if (onLine0 == null && stallSec == null) null else { p, eta, line ->
                    // Only real progress counts: repeated "Retrying…" lines or a percentage that doesn't move do not.
                    val isDownloadLine = line.startsWith("[download]")
                    if (line.contains("Destination:")) { bestPct.set(-1f); finishing.set(false); last.set(System.currentTimeMillis()) } // next file (e.g. audio)
                    if (!isDownloadLine && !line.contains("Retrying") && !line.contains("Got error")) last.set(System.currentTimeMillis())
                    if (isDownloadLine && p > bestPct.get() + 0.05f) { bestPct.set(p); last.set(System.currentTimeMillis()) }
                    if (p >= 99.9f) finishing.set(true)
                    // YouTube refusing the file: stop now and let the next method try, instead of minutes of silent retries.
                    if (stallSec != null && (line.contains("HTTP Error 403") || line.contains("403: Forbidden"))) {
                        forbidden.set(true); kill()
                    }
                    onLine0?.invoke(p, eta, line)
                }
                cont.invokeOnCancellation { try { YoutubeDL.getInstance().destroyProcessById(pid) } catch (_: Throwable) { } }
                val t = Thread({
                    try {
                        val res = YoutubeDL.getInstance().execute(req, pid, onLine)
                        if (cont.isActive) cont.resumeWith(Result.success(res.out ?: ""))
                    } catch (e: YoutubeDL.CanceledException) {
                        if (cont.isActive) cont.resumeWith(Result.failure(
                            if (forbidden.get()) EngineException("ERROR: unable to download video data: HTTP Error 403: Forbidden")
                            else if (timedOut.get()) EngineException("ERROR: timed out (no progress)") else StoppedException()))
                    } catch (e: Throwable) {
                        if (cont.isActive) cont.resumeWith(Result.failure(EngineException(e.message ?: e.javaClass.simpleName, e)))
                    } finally {
                        killer?.shutdownNow()
                    }
                }, "yt-dlp-$pid")
                t.start()
            }
        }

    /** Reads title, duration, thumbnail and the qualities that actually exist. */
    suspend fun info(url: String, platform: Platform, mode: String = "asl@4", timeoutSec: Long = 75): VideoInfo {
        if (!awaitReady()) throw EngineException("ERROR: engine: ${initError ?: "could not start"}")
        waitUpdate()
        val pid = "info-" + System.nanoTime()
        val cookie = accounts.tempCookieFile(platform, pid)
        try {
            val req = YoutubeDLRequest(url)
            req.addOption("--dump-single-json")
            req.addOption("--no-warnings")
            common(req, mode, platform, cookie)
            val out = run(req, pid, timeoutSec, null)
            val dir = File(context.cacheDir, "info").apply { mkdirs() }
            val f = File(dir, "${url.hashCode().toUInt().toString(16)}-$mode.json")
            f.writeText(out)
            // yt-dlp reports its own version in every info JSON.
            try { JSONObject(out).optJSONObject("_version")?.optString("version")?.takeIf { it.isNotBlank() }?.let { cachedVersion = it } } catch (_: Exception) { }
            return parseInfo(out, url, platform, f.absolutePath, mode)
        } finally {
            cookie?.delete()
        }
    }

    /**
     * Analyze. For YouTube, methods are tried in turn while YouTube blocks or refuses the request
     * (bot check, 403, missing formats); after a bot check the engine is updated once and the first methods retried.
     */
    private val infoCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, VideoInfo>>()

    /** Recently analyzed links open instantly (20 minutes). */
    fun cached(url: String): VideoInfo? = infoCache[url]?.takeIf { System.currentTimeMillis() - it.first < 20 * 60_000L }?.second

    suspend fun analyze(url: String, platform: Platform, overMobile: Boolean = false): VideoInfo {
        val key = if (overMobile) "$url|mobile" else url
        infoCache[key]?.takeIf { System.currentTimeMillis() - it.first < 20 * 60_000L }?.second?.let { return it }
        val t0 = System.currentTimeMillis()
        val r = if (platform != Platform.YOUTUBE) info(url, platform, "def@4", 75)
            else analyzeYoutube(url, if (overMobile && !policy.autoCellFallback) CELL_ORDER else null)
        com.videoflow.pro.work.DiagLog.log("info", "${platform.name} video info read in ${System.currentTimeMillis() - t0} ms (method ${r.mode}, ${r.heights.size} qualities)")
        infoCache[key] = System.currentTimeMillis() to r
        return r
    }

    /**
     * YouTube: methods run two at a time in parallel and the first to succeed wins (the other is stopped), so a slow
     * or blocked method no longer costs its whole timeout. After a bot check the engine updates once and starts over.
     */
    private suspend fun analyzeYoutube(url: String, order: List<String>? = null): VideoInfo {
        var last: EngineException? = null
        var updated = false
        var stages = (order ?: youtubeMethods()).chunked(2)
        var i = 0
        while (i < stages.size) {
            var stage = stages[i]
            val cellHeld = stage.any { isCell(it) }
            if (cellHeld) {
                policy.acquireCell()
                if (policy.awaitCell(10_000) == null) {
                    Log.i(TAG, "mobile data not available – skipping ${stage.filter { isCell(it) }}")
                    stage = stage.filterNot { isCell(it) }
                }
            }
            if (stage.isEmpty()) { if (cellHeld) policy.releaseCell(); i++; continue }
            val res = try { race(url, stage) } finally { if (cellHeld) policy.releaseCell() }
            res.first?.let { return it }
            val errs = res.second
            last = errs.lastOrNull() ?: last
            val kinds = errs.map { com.videoflow.pro.core.Errors.classify(it.output) }
            errs.forEachIndexed { k, e ->
                Log.i(TAG, "YouTube ${stage.getOrNull(k)} failed: ${kinds[k]} ${com.videoflow.pro.core.Errors.detail(e.output)}")
                com.videoflow.pro.work.DiagLog.log("youtube", "method ${stage.getOrNull(k)} failed: ${kinds[k]} – ${com.videoflow.pro.core.Errors.detail(e.output)}")
            }
            // A real answer about the video (private, removed, age limit…) – no other method will change it.
            kinds.firstOrNull { !isMethodProblem(it) }?.let { k -> throw errs[kinds.indexOf(k)] }
            if (com.videoflow.pro.core.ErrorKind.BOT_CHECK in kinds && !updated) {
                updated = true
                if (updateAfterBlock()) { stages = (order ?: youtubeMethods()).chunked(2); i = 0; continue }
            }
            i++
        }
        throw last ?: EngineException("ERROR: no method worked")
    }

    private suspend fun race(url: String, methods: List<String>): Pair<VideoInfo?, List<EngineException>> = kotlinx.coroutines.coroutineScope {
        val ch = kotlinx.coroutines.channels.Channel<Result<VideoInfo>>(methods.size)
        val jobs = methods.map { m ->
            launch {
                val r = try { Result.success(info(url, Platform.YOUTUBE, m, if (m.startsWith("tv")) 90 else 35)) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Throwable) { Result.failure(e) }
                ch.trySend(r)
            }
        }
        val errs = ArrayList<EngineException>()
        repeat(methods.size) {
            val r = ch.receive()
            r.getOrNull()?.let { info -> jobs.forEach { it.cancel() }; return@coroutineScope info to errs }
            val e = r.exceptionOrNull()
            errs += (e as? EngineException) ?: EngineException("ERROR: ${e?.message}")
        }
        null to errs
    }

    /** Loads Python + yt-dlp once so the first real request starts fast. */
    suspend fun warmUp() {
        if (!awaitReady()) return
        withContext(Dispatchers.IO) {
            try {
                val t0 = System.currentTimeMillis()
                val req = YoutubeDLRequest(emptyList<String>()); req.addOption("--version")
                val out = (YoutubeDL.getInstance().execute(req, "warm-" + System.nanoTime(), null).out ?: "").trim().lines().lastOrNull() ?: ""
                if (out.isNotBlank()) cachedVersion = out
                Log.i(TAG, "warm-up ${System.currentTimeMillis() - t0} ms ($out)")
            } catch (_: Throwable) { }
        }
    }

    /** Diagnostics only: runs yt-dlp with --skip-download so its step-by-step output reaches [onLine]. */
    suspend fun probeRaw(url: String, clients: String, useProxy: Boolean, remoteEjs: Boolean, useJs: Boolean, onLine: (String) -> Unit, timeoutSec: Long): String {
        awaitReady()
        val req = YoutubeDLRequest(url)
        if (useProxy) req.addOption("--proxy", proxy.url(LocalProxy.Family.V4))
        req.addOption("--cache-dir", File(context.cacheDir, "yt-dlp-probe").absolutePath)
        req.addOption("--no-playlist"); req.addOption("--newline"); req.addOption("--skip-download"); req.addOption("-v")
        if (useJs) jsRuntime()?.let { req.addOption("--js-runtimes", "quickjs:$it") }
        if (remoteEjs) req.addOption("--remote-components", "ejs:github")
        if (clients != "default") req.addOption("--extractor-args", "youtube:player_client=$clients")
        return run(req, "probe-" + System.nanoTime(), timeoutSec, { _, _, l -> onLine(l) })
    }

    data class DownloadResult(val files: List<File>, val main: File, val width: Int, val height: Int)

    /**
     * Downloads into a private work folder (resumable with --continue). [attempt] chooses the method:
     * 0 = same as analysis, 1 = the other YouTube method, 2+ = alternative clients + single-file format.
     */
    suspend fun download(
        id: String, url: String, platform: Platform, choice: Choice, attempt: Int, infoMode: String, infoPath: String?,
        speedLimitKb: Int, subtitles: Boolean, onLine: (Float, Long, String) -> Unit,
    ): DownloadResult {
        if (!awaitReady()) throw EngineException("ERROR: engine: ${initError ?: "could not start"}")
        waitUpdate()
        val dir = workDir(id).apply { mkdirs() }
        val cookie = accounts.tempCookieFile(platform, id)
        try {
            val info = infoPath?.let { File(it) }
            val reuse = attempt == 0 && info != null && isCell(normalizeMode(infoMode)) == isCell(downloadMethod(platform, infoMode, 0)) && info.exists() && System.currentTimeMillis() - info.lastModified() < 3 * 3600_000L
            val req = if (reuse) YoutubeDLRequest(emptyList<String>()) else YoutubeDLRequest(url)
            if (reuse) req.addOption("--load-info-json", info!!.absolutePath)
            req.addOption("-f", Formats.selector(choice, singleFile = attempt >= 2))
            Formats.containerOptions(choice).forEach { (k, v) -> if (v == null) req.addOption(k) else req.addOption(k, v) }
            val mode = downloadMethod(platform, infoMode, attempt)
            common(req, mode, platform, cookie)
            req.addOption("-o", dir.absolutePath + "/%(title).90B [%(id)s].%(ext)s")
            req.addOption("--windows-filenames")
            req.addOption("--no-mtime")
            req.addOption("--newline")
            req.addOption("--write-info-json")
            req.addOption("--no-write-playlist-metafiles")
            req.addOption("--retries", "4")
            req.addOption("--fragment-retries", "6")
            req.addOption("--retry-sleep", "http:exp=1:8")
            req.addOption("--retry-sleep", "fragment:exp=1:8")
            req.addOption("--continue")
            if (speedLimitKb > 0) req.addOption("--limit-rate", "${speedLimitKb}K")
            if (subtitles && !choice.isAudio) {
                req.addOption("--write-subs")
                req.addOption("--sub-langs", "en.*,ar.*,-live_chat")
                req.addOption("--convert-subs", "srt")
            }
            run(req, id, null, onLine, stallSec = 90)
            val files = dir.listFiles()?.filter { f ->
                f.isFile && !f.name.endsWith(".part") && !f.name.endsWith(".ytdl") && !f.name.contains(".temp.") &&
                    !f.name.endsWith(".json") && !Regex("""\.f\d+\.\w+$""").containsMatchIn(f.name)
            }.orEmpty()
            val media = files.filter { !it.name.endsWith(".srt") && !it.name.endsWith(".vtt") && !it.name.endsWith(".ass") }
            val main = media.maxByOrNull { it.length() } ?: throw EngineException("ERROR: no file was produced")
            if (main.length() < 1024) throw EngineException("ERROR: downloaded file is too small (${main.length()} bytes)")
            var w = 0; var h = 0
            dir.listFiles()?.firstOrNull { it.name.endsWith(".info.json") }?.let {
                try {
                    val o = JSONObject(it.readText())
                    w = o.optInt("width", 0); h = o.optInt("height", 0)
                } catch (_: Exception) { }
            }
            val subs = files.filter { it != main && (it.name.endsWith(".srt") || it.name.endsWith(".vtt")) }
            return DownloadResult(listOf(main) + subs, main, w, h)
        } finally {
            cookie?.delete()
        }
    }

    fun stop(id: String) { try { YoutubeDL.getInstance().destroyProcessById(id) } catch (_: Throwable) { } }

    fun workDir(id: String): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(File(base, "work"), id)
    }

    fun deleteWork(id: String) { workDir(id).deleteRecursively() }

    /** Bytes already downloaded into the work folder (partial files included). */
    fun partialBytes(id: String): Long = workDir(id).listFiles()?.sumOf { it.length() } ?: 0L

    /** Updates yt-dlp from its GitHub releases, only over the allowed network. */
    suspend fun update(force: Boolean): String = withContext(Dispatchers.IO) {
        if (!awaitReady()) throw EngineException("engine not ready")
        val prefs = context.getSharedPreferences("engine", Context.MODE_PRIVATE)
        if (!force && System.currentTimeMillis() - prefs.getLong("lastUpdate", 0) < 12 * 3600_000L) return@withContext "SKIPPED"
        val net = policy.allowed.value ?: throw EngineException("ERROR: no allowed network")
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        updating = true
        try {
            // In-process HTTP calls of the updater follow the allowed network while it runs.
            cm.bindProcessToNetwork(net.network)
            val st = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong("lastUpdate", System.currentTimeMillis()).apply()
            cachedVersion = null
            st?.toString() ?: "UNKNOWN"
        } finally {
            cm.bindProcessToNetwork(null)
            updating = false
        }
    }

    companion object {
        private const val TAG = "VFEngine"

        /** Old saved method names → new ones. */
        fun normalizeMode(mode: String): String = when (mode) {
            "fast" -> "asl@4"; "full" -> "def@4"; "alt" -> "tv@4"
            else -> {
                val m = if (mode.contains('@')) mode else "$mode@4"
                m.replace("tvs@", "asl@").replace("auto@", "def@")
            }
        }

        /** "…@4c" / "…@6c": the method runs over mobile data instead of the allowed network. */
        fun isCell(mode: String) = mode.endsWith("c") && mode.contains('@')

        /** Methods for a download the user moved to mobile data. */
        val CELL_ORDER = listOf("asl@4c", "def@4c", "asl@6c", "def@6c", "and@4c")

        fun methodOrder(ipv6: Boolean, cell: Boolean = false): List<String> {
            val base = baseOrder(ipv6)
            // Wi-Fi and mobile data mode: if the two best methods are blocked on Wi-Fi, try them over mobile data next.
            return if (!cell) base else base.take(2) + listOf("asl@4c", "def@4c") + base.drop(2) + "and@4c"
        }

        private fun baseOrder(ipv6: Boolean): List<String> {
            // Order from live checks (Dec 2026): android_sdkless / android / defaults download without JavaScript;
            // android_vr formats get HTTP 403; web/TV clients need a JS runtime that is too slow on phones.
            // "and" (android) only offers 360p, so it comes after the two that offer every quality.
            val v4 = listOf("asl@4", "def@4", "and@4", "vr@4", "tv@4")
            return if (ipv6) listOf("asl@4", "def@4", "asl@6", "def@6", "and@4", "and@6", "vr@4", "tv@4") else v4
        }

        /** The method for download attempt n: the one analysis used, then the following ones in order. */
        fun nextMethod(order: List<String>, start: String, attempt: Int): String {
            val i = order.indexOf(start).coerceAtLeast(0)
            return order[(i + attempt) % order.size]
        }

        /** Errors where another YouTube method may succeed. */
        fun isMethodProblem(k: com.videoflow.pro.core.ErrorKind) = k in setOf(
            com.videoflow.pro.core.ErrorKind.BOT_CHECK, com.videoflow.pro.core.ErrorKind.FORBIDDEN_403,
            com.videoflow.pro.core.ErrorKind.UNKNOWN, com.videoflow.pro.core.ErrorKind.NOT_FOUND,
            com.videoflow.pro.core.ErrorKind.TIMEOUT, com.videoflow.pro.core.ErrorKind.IP_BLOCKED,
            com.videoflow.pro.core.ErrorKind.LOGIN_REQUIRED,
        )

        fun parseInfo(json: String, url: String, platform: Platform, infoPath: String?, mode: String): VideoInfo {
            var o = JSONObject(json)
            if (o.optString("_type") == "playlist") {
                val entries = o.optJSONArray("entries")
                if (entries != null && entries.length() > 0) o = entries.getJSONObject(0)
            }
            val formats = o.optJSONArray("formats")
            val heights = sortedSetOf<Int>(compareByDescending { it })
            var hasAudio = false; var hasVideo = false
            if (formats != null) for (i in 0 until formats.length()) {
                val f = formats.getJSONObject(i)
                val v = f.optString("vcodec", "")
                val a = f.optString("acodec", "")
                val h = f.optInt("height", 0)
                if (v != "none" && (v.isNotEmpty() || h > 0)) { hasVideo = true; if (h > 0) heights.add(h) }
                if (a.isNotEmpty() && a != "none") hasAudio = true
                if (v.isEmpty() && a.isEmpty() && h == 0) { hasVideo = true; hasAudio = true } // direct files often have no codec info
            }
            if (heights.isEmpty() && o.optInt("height", 0) > 0) { heights.add(o.optInt("height")); hasVideo = true }
            if (formats == null || formats.length() == 0) { hasVideo = true; hasAudio = true }
            val thumb = o.optString("thumbnail", "").ifEmpty {
                o.optJSONArray("thumbnails")?.let { a -> if (a.length() > 0) a.getJSONObject(a.length() - 1).optString("url", "") else "" } ?: ""
            }
            val dur = o.optDouble("duration", Double.NaN).let { if (it.isNaN()) null else it.toLong() }
            val approx = o.optLong("filesize", 0).takeIf { it > 0 } ?: o.optLong("filesize_approx", 0).takeIf { it > 0 }
            return VideoInfo(
                url = url, platform = platform, id = o.optString("id").ifEmpty { null },
                title = o.optString("title").ifEmpty { o.optString("fulltitle") }.ifEmpty { "Video" },
                uploader = o.optString("uploader").ifEmpty { o.optString("channel").ifEmpty { o.optString("uploader_id") } }.ifEmpty { null },
                durationSec = dur, thumbnail = thumb.ifEmpty { null }, heights = heights.toList(),
                hasAudio = hasAudio, hasVideo = hasVideo, isLive = o.optBoolean("is_live", false),
                extractor = o.optString("extractor_key").ifEmpty { null }, infoPath = infoPath, mode = mode, approxBytes = approx,
            )
        }
    }
}
