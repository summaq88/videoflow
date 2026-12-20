package com.videoflow.pro

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.Errors
import com.videoflow.pro.core.LinkResult
import com.videoflow.pro.core.Links
import com.videoflow.pro.data.DlState
import com.videoflow.pro.engine.EngineException
import com.videoflow.pro.work.EnqueueResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Real extraction + download per platform, from the test machine's network (a data-center IP:
 * some sites block or demand sign-in there that work from a home connection). Each result is reported.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PlatformTest {
    private fun check(name: String, url: String, quality: String = "360", format: String = "mp4") = runBlocking {
        T.baseline()
        val ok = Links.parse(url) as LinkResult.Ok
        val t0 = System.currentTimeMillis()
        val info = try { Graph.engine.analyze(ok.url, ok.platform) } catch (e: EngineException) {
            val msg = "analyze: ${Errors.classify(e.output)} – ${Errors.detail(e.output)}"
            T.report("platform_$name", "FAIL", msg); throw AssertionError(msg)
        }
        val tAnalyze = (System.currentTimeMillis() - t0) / 1000
        val q = if (format == "mp3") "audio" else com.videoflow.pro.core.Formats.resolveQuality(quality, info.heights)
        val r = Graph.repo.enqueue(info.url, info.platform, Choice(format, q), info, force = true)
        val id = (r as EnqueueResult.Added).item.id
        val done = T.waitState(id, 420_000, DlState.COMPLETED, DlState.FAILED)
        if (done?.state != DlState.COMPLETED) {
            val msg = "download: ${done?.state} ${done?.error} – ${done?.errorDetail}"
            T.report("platform_$name", "FAIL", msg); throw AssertionError(msg)
        }
        val (size, dur) = T.verifyMedia(Uri.parse(done.fileUri), 20_000)
        val qualities = info.heights.joinToString(",")
        T.report("platform_$name", "PASS", "\"${info.title.take(50)}\" qualities=[$qualities] chose=$q size=$size dur=${dur / 1000}s analyze=${tAnalyze}s ${done.width}x${done.height}")
        assertEquals(DlState.COMPLETED, done.state); assertTrue(size > 0)
    }

    /** How fast the sheet can open (quick preview) and how long the full quality list takes. */
    @Test fun p00_speed() = runBlocking {
        T.baseline(); Graph.engine.awaitReady(); Graph.engine.warmUp()
        val rows = ArrayList<String>()
        var slowPreview = false
        for ((name, url, p) in listOf(
            Triple("youtube", "https://www.youtube.com/watch?v=dQw4w9WgXcQ", com.videoflow.pro.core.Platform.YOUTUBE),
            Triple("tiktok", "https://www.tiktok.com/@patroxofficial/video/6742501081818877190", com.videoflow.pro.core.Platform.TIKTOK),
            Triple("direct", T.SMALL, com.videoflow.pro.core.Platform.DIRECT),
        )) {
            val t0 = System.currentTimeMillis()
            val q = Graph.preview.quick(url, p)
            val tq = System.currentTimeMillis() - t0
            val t1 = System.currentTimeMillis()
            val full = try { Graph.engine.analyze(url, p).let { "${it.mode} ${it.heights.size} qualities" } } catch (e: Exception) { "failed: ${e.message?.take(80)}" }
            val tf = System.currentTimeMillis() - t1
            val t2 = System.currentTimeMillis(); Graph.engine.analyze(url, p); val tc = System.currentTimeMillis() - t2
            if (tq > 3000) slowPreview = true
            rows += "$name: preview ${tq} ms (\"${q?.title?.take(30)}\"), full analysis ${tf} ms ($full), again ${tc} ms"
        }
        T.report("speed", if (slowPreview) "FAIL" else "PASS", rows.joinToString("; "))
        assertTrue("preview slower than 3 s: $rows", !slowPreview)
    }

    /** The user's path: YouTube at the default "Best" quality, started from the quick preview (no full analysis yet). */
    @Test fun p11_youtubeBestFromQuickPreview() = runBlocking {
        T.baseline()
        val url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        val q = Graph.preview.quick(url, com.videoflow.pro.core.Platform.YOUTUBE)
        val quick = com.videoflow.pro.engine.VideoInfo(url, com.videoflow.pro.core.Platform.YOUTUBE, "dQw4w9WgXcQ", q?.title ?: "x", q?.author, null, q?.thumbnail,
            emptyList(), true, true, false, null, null, "asl@4", null)
        val t0 = System.currentTimeMillis()
        val id = (Graph.repo.enqueue(url, quick.platform, Choice("mp4", "best"), quick, force = true) as EnqueueResult.Added).item.id
        val started = T.waitUntil(90_000) { (T.item(id)?.progress ?: 0f) > 0.02f || T.item(id)?.state == DlState.COMPLETED }
        val tStart = (System.currentTimeMillis() - t0) / 1000
        val done = T.waitState(id, 600_000, DlState.COMPLETED, DlState.FAILED)
        val log = com.videoflow.pro.work.DownloadLog.read(T.ctx, id).lines().filter { it.startsWith("[VideoFlow]") || it.contains("ERROR") || it.contains("format(s)") }.takeLast(8).joinToString(" | ")
        if (done?.state != DlState.COMPLETED) { T.report("youtube_best_quick", "FAIL", "progress started=$started after ${tStart}s; state=${done?.state} ${done?.error} ${done?.errorDetail} || $log"); throw AssertionError(log) }
        val (size, dur) = T.verifyMedia(Uri.parse(done.fileUri), 1_000_000)
        T.report("youtube_best_quick", "PASS", "progress after ${tStart}s, done in ${(System.currentTimeMillis() - t0) / 1000}s: ${done.width}x${done.height} ${size / 1048576} MB ${dur / 1000}s || $log")
    }

    @Test fun p12_youtube1080Analyzed() = runBlocking {
        T.baseline()
        val url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        val info = Graph.engine.analyze(url, com.videoflow.pro.core.Platform.YOUTUBE)
        val t0 = System.currentTimeMillis()
        val id = (Graph.repo.enqueue(url, info.platform, Choice("mp4", "1080"), info, force = true) as EnqueueResult.Added).item.id
        val done = T.waitState(id, 600_000, DlState.COMPLETED, DlState.FAILED)
        if (done?.state != DlState.COMPLETED) { T.report("youtube_1080", "FAIL", "${done?.state} ${done?.error} ${done?.errorDetail}"); throw AssertionError("1080 failed") }
        val (size, _) = T.verifyMedia(Uri.parse(done.fileUri), 1_000_000)
        T.report("youtube_1080", "PASS", "${done.width}x${done.height} ${size / 1048576} MB in ${(System.currentTimeMillis() - t0) / 1000}s (method ${info.mode})")
        assertTrue("not 1080p: ${done.height}", done.height >= 1000 || done.width >= 1000)
    }

    @Test fun p01_youtube() = check("youtube", "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
    @Test fun p02_youtubeShorts() = check("youtube_shorts", "https://www.youtube.com/shorts/dQw4w9WgXcQ", quality = "240")
    @Test fun p03_instagramReel() = check("instagram_reel", "https://www.instagram.com/reel/Chunk8-jurw/")
    @Test fun p04_tiktok() = check("tiktok", "https://www.tiktok.com/@patroxofficial/video/6742501081818877190")
    @Test fun p05_x() = check("x_twitter", "https://x.com/captainamerica/status/719944021058060289")
    @Test fun p06_vimeo() = check("vimeo", "https://vimeo.com/76979871")
    @Test fun p07_facebook() = check("facebook", "https://www.facebook.com/facebook/videos/10153231379946729/")
    @Test fun p08_pinterest() = check("pinterest", "https://www.pinterest.com/pin/664281013778109217/")
    @Test fun p09_direct() = check("direct_mp4", T.SMALL)
    @Test fun p10_audioMp3() = check("youtube_mp3", "https://www.youtube.com/watch?v=dQw4w9WgXcQ", format = "mp3")
}
