package com.videoflow.pro

import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.Platform
import com.videoflow.pro.data.DlState
import com.videoflow.pro.work.DownloadLog
import com.videoflow.pro.work.EnqueueResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** The checks from the "stuck at reading video info" report: real steps, offline playback, dead servers, full phone. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ReliabilityTest {
    private val yt = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"

    /** YouTube link queued with no video info (the path that used to sit at "reading video info"), 0 → 100 %,
     *  real steps in order, then played back with Wi-Fi AND mobile data switched off. */
    @Test fun q1_youtubeStepsThenOfflinePlayback() = runBlocking {
        T.baseline(); Graph.engine.awaitReady()
        val t0 = System.currentTimeMillis()
        val id = (Graph.repo.enqueue(yt, Platform.YOUTUBE, Choice("mp4", "360"), null, force = true) as EnqueueResult.Added).item.id
        var firstProgressMs = -1L
        val end = System.currentTimeMillis() + 600_000
        while (System.currentTimeMillis() < end) {
            val it = Graph.dao.get(id) ?: break
            if (firstProgressMs < 0 && it.progress > 0f) firstProgressMs = System.currentTimeMillis() - t0
            if (it.state == DlState.COMPLETED || it.state == DlState.FAILED) break
            Thread.sleep(250)
        }
        val d = Graph.dao.get(id)
        val log = DownloadLog.read(T.ctx, id)
        if (d?.state != DlState.COMPLETED) { T.report("youtube_no_info_0_to_100", "FAIL", "${d?.state} ${d?.error} | ${log.takeLast(500)}"); throw AssertionError("not completed") }
        val steps = listOf("reading video info", "video info ready", "Destination", "saving file")
        val pos = steps.map { log.indexOf(it) }
        val inOrder = pos.all { it >= 0 } && pos.zipWithNext().all { (a, b) -> a < b }
        val infoLine = log.lines().firstOrNull { it.contains("video info ready") }?.substringAfter("[VideoFlow] ") ?: "?"
        T.report("youtube_no_info_0_to_100", if (inOrder) "PASS" else "FAIL",
            "first progress after ${firstProgressMs / 1000.0}s, 100% after ${(System.currentTimeMillis() - t0) / 1000}s; $infoLine; steps logged in order=$inOrder")
        assertTrue("steps missing or out of order: $pos", inOrder)

        // Offline playback from the saved file.
        val uri = Uri.parse(d.fileUri)
        T.wifi(false); T.data(false)
        T.waitUntil(30_000, what = "offline") { Graph.policy.allowed.value == null && Graph.policy.cellNetwork() == null }
        try {
            val mmr = MediaMetadataRetriever(); mmr.setDataSource(T.ctx, uri)
            val frame = mmr.getFrameAtTime(60_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: mmr.getFrameAtTime(2_000_000L) ?: mmr.getFrameAtTime()
            val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            mmr.release()
            val mp = MediaPlayer(); mp.setDataSource(T.ctx, uri); mp.prepare(); mp.start()
            Thread.sleep(3000)
            val playedMs = mp.currentPosition; val playing = mp.isPlaying
            mp.stop(); mp.release()
            val ok = frame != null && durMs > 200_000 && playedMs > 1000
            T.report("offline_playback", if (ok) "PASS" else "FAIL",
                "network off (Wi-Fi and mobile data); frame at 1:00 decoded=${frame != null} ${frame?.width}x${frame?.height}; duration ${durMs / 1000}s; MediaPlayer played ${playedMs} ms (playing=$playing)")
            assertTrue("offline playback failed", ok)
        } finally { T.wifi(true); T.data(true) }
    }

    /** A server that does not exist and one that never answers: both must end in Failed with a reason, never stay at 0 %. */
    @Test fun q2_unreachableServers() = runBlocking {
        T.baseline()
        for ((name, url) in listOf("dns" to "https://videoflow-test-server.invalid/video.mp4", "no_answer" to "https://example.com:81/video.mp4")) {
            val t0 = System.currentTimeMillis()
            val item = T.enqueueDirect(url, analyze = false)
            val d = T.waitState(item.id, 900_000, DlState.FAILED, DlState.COMPLETED)
            val s = (System.currentTimeMillis() - t0) / 1000
            val ok = d?.state == DlState.FAILED && d.error != null
            T.report("server_unavailable_$name", if (ok) "PASS" else "FAIL", "$url → ${d?.state} ${d?.error} after ${s}s (with automatic retries)")
            assertTrue("$name did not fail cleanly", ok)
        }
    }

    /** Full phone: refused before starting, and stopped mid-download when space runs out (partial file removed). */
    @Test fun q3_insufficientStorage() = runBlocking {
        T.baseline()
        try {
            Graph.freeSpaceOverride = 10_000_000L
            val a = T.enqueueDirect(T.SMALL, analyze = false)
            val da = T.waitState(a.id, 60_000, DlState.FAILED, DlState.COMPLETED)
            Graph.freeSpaceOverride = null

            val id = (Graph.repo.enqueue(yt, Platform.YOUTUBE, Choice("mp4", "1080"), null, force = true) as EnqueueResult.Added).item.id
            T.waitUntil(300_000, what = "progress") { (Graph.dao.get(id)?.progress ?: 0f) > 0.02f || Graph.dao.get(id)?.state?.isActive == false }
            Graph.freeSpaceOverride = 5_000_000L
            val db = T.waitState(id, 60_000, DlState.FAILED, DlState.COMPLETED)
            Graph.freeSpaceOverride = null
            Thread.sleep(2000)
            val left = Graph.engine.partialBytes(id)
            val ok = da?.state == DlState.FAILED && da.error == "STORAGE" && db?.state == DlState.FAILED && db.error == "STORAGE" && left == 0L
            T.report("insufficient_storage", if (ok) "PASS" else "FAIL",
                "simulated free space: 10 MB before start → ${da?.state} ${da?.error}; 5 MB during a 1080p download → ${db?.state} ${db?.error} at ${((db?.progress ?: 0f) * 100).toInt()}%, partial files left=$left bytes")
            assertTrue("storage handling", ok)
        } finally { Graph.freeSpaceOverride = null }
    }

    /** Settings → Diagnostic log has the steps and no secrets. */
    @Test fun q4_diagnosticLog() = runBlocking {
        val text = com.videoflow.pro.work.DiagLog.read(T.ctx)
        val hasSteps = text.contains("video info read") || text.contains("reading video info")
        val secretFree = !Regex("""://[^/\s:@]+:[^/\s@]+@""").containsMatchIn(text) && !text.contains("sessionid=") || text.contains("sessionid=***")
        T.report("diagnostic_log", if (hasSteps && secretFree) "PASS" else "FAIL", "${text.length} chars, steps present=$hasSteps, no proxy key or cookies=$secretFree")
        assertTrue(hasSteps && secretFree)
    }
}
