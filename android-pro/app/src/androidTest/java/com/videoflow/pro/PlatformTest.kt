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
