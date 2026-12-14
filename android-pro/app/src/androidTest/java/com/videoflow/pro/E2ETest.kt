package com.videoflow.pro

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.NetMode
import com.videoflow.pro.net.Transport
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Real downloads on the device/emulator: engine, background work, pause/resume, interruptions, network modes, playback. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class E2ETest {

    @After fun restore() { runBlocking { T.wifi(true); T.data(true); T.shell("dumpsys deviceidle unforce"); T.shell("input keyevent KEYCODE_WAKEUP") } }

    private fun run(name: String, block: suspend () -> String) = runBlocking {
        try { val d = block(); T.report(name, "PASS", d) } catch (e: Throwable) { T.report(name, "FAIL", e.toString().take(500)); throw e }
    }

    @Test fun t01_engineStarts() = run("engine_starts") {
        assertTrue("engine init: ${Graph.engine.initError}", Graph.engine.awaitReady())
        T.baseline()
        val info = Graph.engine.analyze(T.SMALL, com.videoflow.pro.core.Platform.DIRECT)
        assertTrue(info.title.isNotBlank())
        val v = Graph.engine.version()
        assertTrue("yt-dlp version empty", v.isNotBlank())
        "yt-dlp $v, QuickJS=${Graph.engine.hasJsRuntime()}"
    }

    @Test fun t02_directDownloadAndPlayback() = run("direct_download_playback") {
        T.baseline()
        val it = T.enqueueDirect(T.SMALL)
        val done = T.waitState(it.id, 180_000, DlState.COMPLETED, DlState.FAILED)
        assertEquals("state (error=${done?.error} ${done?.errorDetail})", DlState.COMPLETED, done?.state)
        val uri = Uri.parse(done!!.fileUri)
        val (size, dur) = T.verifyMedia(uri, 500_000)
        val rel = T.relPath(uri)
        assertEquals("Download/VideoFlow/", rel)
        // Real playback through ExoPlayer (the in-app player)
        val ready = CountDownLatch(1); var err: String? = null
        Handler(Looper.getMainLooper()).post {
            val p = ExoPlayer.Builder(T.ctx).build()
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) { ready.countDown(); p.release() } }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) { err = error.message; ready.countDown(); p.release() }
            })
            p.setMediaItem(MediaItem.fromUri(uri)); p.prepare(); p.playWhenReady = true
        }
        assertTrue("player not ready", ready.await(30, TimeUnit.SECONDS)); assertTrue("player error $err", err == null)
        "file=${done.fileName} size=$size durationMs=$dur path=$rel ${done.width}x${done.height}"
    }

    @Test fun t03_pauseAndResumeContinuesPartialFile() = run("pause_resume") {
        T.baseline()
        T.settings { it.copy(speedLimitKb = 300) }
        val it = T.enqueueDirect(T.MEDIUM)
        assertTrue("never reached 20%", T.waitUntil(120_000) { (T.item(it.id)?.progress ?: 0f) > 0.2f })
        Graph.repo.pause(it.id)
        val paused = T.waitState(it.id, 10_000, DlState.PAUSED)
        assertEquals(DlState.PAUSED, paused?.state)
        delay(2500)
        val partial1 = Graph.engine.partialBytes(it.id)
        assertTrue("no partial file kept ($partial1)", partial1 > 500_000)
        delay(5000)
        assertEquals("bytes changed while paused", partial1, Graph.engine.partialBytes(it.id))
        Graph.repo.resume(it.id)
        // After resuming, progress must continue from the partial file, not restart at 0.
        var firstPct = -1f
        T.waitUntil(60_000, 200) { val x = T.item(it.id); if (x?.state == DlState.DOWNLOADING && x.progress > 0f) { firstPct = x.progress; true } else x?.state == DlState.COMPLETED }
        val done = T.waitState(it.id, 180_000, DlState.COMPLETED, DlState.FAILED)
        assertEquals("state ${done?.error} ${done?.errorDetail}", DlState.COMPLETED, done?.state)
        val (size, _) = T.verifyMedia(Uri.parse(done!!.fileUri), 4_500_000)
        assertTrue("resumed from start (first progress $firstPct)", firstPct < 0 || firstPct >= 0.15f)
        "partialAtPause=$partial1 firstProgressAfterResume=$firstPct finalSize=$size"
    }

    @Test fun t04_interruptedByNetworkLossResumes() = run("network_interruption_resume") {
        T.baseline()
        T.settings { it.copy(speedLimitKb = 300) }
        val it = T.enqueueDirect(T.MEDIUM)
        assertTrue(T.waitUntil(120_000) { (T.item(it.id)?.progress ?: 0f) > 0.15f })
        T.wifi(false); T.data(false)
        val waiting = T.waitState(it.id, 40_000, DlState.WAITING_NETWORK, DlState.QUEUED)
        assertNotNull("did not pause on connection loss (state ${T.item(it.id)?.state})", waiting)
        val partial = Graph.engine.partialBytes(it.id)
        delay(8000)
        T.wifi(true); T.data(true)
        val done = T.waitState(it.id, 240_000, DlState.COMPLETED, DlState.FAILED)
        assertEquals("state ${done?.error} ${done?.errorDetail}", DlState.COMPLETED, done?.state)
        val (size, _) = T.verifyMedia(Uri.parse(done!!.fileUri), 4_500_000)
        "stateAfterLoss=${waiting?.state} partial=$partial finalSize=$size"
    }

    @Test fun t05_wifiOnlyNeverUsesMobileData() = run("wifi_only") {
        T.baseline()
        T.settings { it.copy(netMode = NetMode.WIFI_ONLY, speedLimitKb = 400) }
        assertTrue("no wifi network", T.waitUntil(30_000) { Graph.policy.allowed.value?.transport == Transport.WIFI })
        val it = T.enqueueDirect(T.MEDIUM)
        assertTrue(T.waitUntil(120_000) { (T.item(it.id)?.progress ?: 0f) > 0.15f })
        // Wi-Fi goes away mid-download: must stop, must not continue on mobile data.
        val cell0 = Graph.proxy.cellularBytes.get()
        T.wifi(false)
        assertTrue("allowed network not cleared", T.waitUntil(30_000) { Graph.policy.allowed.value == null })
        val w = T.waitState(it.id, 40_000, DlState.WAITING_NETWORK, DlState.QUEUED)
        assertNotNull("not waiting after wifi off (state ${T.item(it.id)?.state})", w)
        val p0 = Graph.engine.partialBytes(it.id)
        delay(15_000)
        val p1 = Graph.engine.partialBytes(it.id)
        assertEquals("bytes downloaded without Wi-Fi", p0, p1)
        assertEquals("mobile data used in Wi-Fi only mode", cell0, Graph.proxy.cellularBytes.get())
        T.wifi(true)
        val done = T.waitState(it.id, 240_000, DlState.COMPLETED, DlState.FAILED)
        assertEquals("state ${done?.error} ${done?.errorDetail}", DlState.COMPLETED, done?.state)
        assertEquals("mobile data used in Wi-Fi only mode", cell0, Graph.proxy.cellularBytes.get())
        "stateWithoutWifi=${w?.state} bytesFrozen=$p0 cellularBytesDelta=0 wifiBytes=${Graph.proxy.wifiBytes.get()}"
    }

    @Test fun t06_mobileOnlyUsesCellularWhileWifiConnected() = run("mobile_only") {
        T.baseline()
        T.settings { it.copy(netMode = NetMode.MOBILE_ONLY) }
        val got = T.waitUntil(45_000) { Graph.policy.allowed.value?.transport == Transport.CELLULAR }
        assertTrue("cellular network not available while Wi-Fi is on (allowed=${Graph.policy.allowed.value})", got)
        val wifi0 = Graph.proxy.wifiBytes.get(); val cell0 = Graph.proxy.cellularBytes.get()
        val it = T.enqueueDirect(T.SMALL)
        val done = T.waitState(it.id, 180_000, DlState.COMPLETED, DlState.FAILED)
        assertEquals("state ${done?.error} ${done?.errorDetail}", DlState.COMPLETED, done?.state)
        val cell = Graph.proxy.cellularBytes.get() - cell0; val wifi = Graph.proxy.wifiBytes.get() - wifi0
        assertTrue("download did not go over cellular ($cell bytes)", cell > 900_000)
        assertEquals("Wi-Fi used in mobile only mode", 0L, wifi)
        // Mobile data off → nothing allowed, even though Wi-Fi is still connected.
        T.data(false)
        assertTrue("still allowed with mobile data off", T.waitUntil(30_000) { Graph.policy.allowed.value == null })
        "cellularBytes=$cell wifiBytes=$wifi; with data off allowed=null"
    }

    @Test fun t07_bothModeUsesDefaultNetwork() = run("wifi_and_mobile") {
        T.baseline()
        T.settings { it.copy(netMode = NetMode.ANY) }
        assertTrue(T.waitUntil(20_000) { Graph.policy.allowed.value != null })
        val t1 = Graph.policy.allowed.value!!.transport
        val it = T.enqueueDirect(T.SMALL)
        assertEquals(DlState.COMPLETED, T.waitState(it.id, 180_000, DlState.COMPLETED, DlState.FAILED)?.state)
        T.wifi(false)
        val switched = T.waitUntil(40_000) { Graph.policy.allowed.value?.transport == Transport.CELLULAR }
        assertTrue("did not fall back to mobile data", switched)
        val it2 = T.enqueueDirect(T.SMALL)
        assertEquals(DlState.COMPLETED, T.waitState(it2.id, 180_000, DlState.COMPLETED, DlState.FAILED)?.state)
        "withWifi=$t1 afterWifiOff=CELLULAR, both downloads completed"
    }

    @Test fun t08_screenOffAndDozeKeepsDownloading() = run("screen_off_doze") {
        T.baseline()
        T.settings { it.copy(speedLimitKb = 400, background = true) }
        val it = T.enqueueDirect(T.MEDIUM)
        assertTrue(T.waitUntil(120_000) { T.item(it.id)?.state == DlState.DOWNLOADING })
        T.shell("input keyevent KEYCODE_HOME")
        T.shell("input keyevent KEYCODE_SLEEP")
        T.shell("dumpsys battery unplug")
        val idle = T.shell("dumpsys deviceidle force-idle")
        val done = T.waitState(it.id, 240_000, DlState.COMPLETED, DlState.FAILED)
        val screen = T.shell("dumpsys power | grep -m1 -E 'mWakefulness='").trim()
        T.shell("dumpsys deviceidle unforce"); T.shell("dumpsys battery reset"); T.shell("input keyevent KEYCODE_WAKEUP")
        assertEquals("state ${done?.error} ${done?.errorDetail}", DlState.COMPLETED, done?.state)
        T.verifyMedia(Uri.parse(done!!.fileUri), 4_500_000)
        "completed with screen off ($screen) and doze forced (${idle.trim().take(60)})"
    }

    @Test fun t09_duplicateIsDetected() = run("duplicate_detection") {
        T.baseline()
        T.settings { it.copy(skipDuplicates = true) }
        val ok = com.videoflow.pro.core.Links.parse(T.SMALL) as com.videoflow.pro.core.LinkResult.Ok
        val info = Graph.engine.analyze(ok.url, ok.platform)
        val r1 = Graph.repo.enqueue(ok.url, ok.platform, com.videoflow.pro.core.Choice("mp4", "best"), info)
        val id = (r1 as? com.videoflow.pro.work.EnqueueResult.Added)?.item?.id
        if (id != null) T.waitState(id, 180_000, DlState.COMPLETED, DlState.FAILED)
        val r2 = Graph.repo.enqueue(ok.url, ok.platform, com.videoflow.pro.core.Choice("mp4", "best"), info)
        assertTrue("duplicate not detected: $r2", r2 is com.videoflow.pro.work.EnqueueResult.AlreadyDone || r2 is com.videoflow.pro.work.EnqueueResult.AlreadyActive)
        "second request → ${r2::class.simpleName}"
    }

    @Test fun t10_unsupportedAndInvalidLinksReported() = run("unsupported_links") {
        T.baseline()
        val bad = com.videoflow.pro.core.Links.parse("http://192.168.0.1/video.mp4")
        assertTrue(bad is com.videoflow.pro.core.LinkResult.Bad)
        val err = try { Graph.engine.analyze("https://example.com/", com.videoflow.pro.core.Platform.OTHER); "no error" } catch (e: com.videoflow.pro.engine.EngineException) { com.videoflow.pro.core.Errors.classify(e.output).name }
        assertTrue("unexpected: $err", err == "UNSUPPORTED" || err == "NOT_FOUND")
        "private address refused; example.com → $err"
    }
}
