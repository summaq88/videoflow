package com.videoflow.pro

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.Platform
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/** Diagnostic: checks QuickJS on the device and every YouTube method, analysis + a real 360p download. */
@RunWith(AndroidJUnit4::class)
class YoutubeProbeTest {
    @Test fun probe() = runBlocking {
        T.baseline()
        Graph.engine.awaitReady()
        val upd = try { Graph.engine.update(force = true) } catch (e: Exception) { "update failed: ${e.message}" }
        T.report("probe_engine", "INFO", "update=$upd version=${Graph.engine.version()}")
        val qjs = File(T.ctx.applicationInfo.nativeLibraryDir, "libqjs.so")
        val qOut = try {
            val p = ProcessBuilder(qjs.absolutePath, "-e", "console.log('qjs', 6*7)").redirectErrorStream(true).start()
            val ok = p.waitFor(20, TimeUnit.SECONDS)
            (if (ok) "exit=${p.exitValue()} " else "TIMEOUT ") + p.inputStream.bufferedReader().readText().take(200)
        } catch (e: Exception) { "error ${e.message}" }
        T.report("probe_quickjs", if (qOut.contains("qjs 42")) "PASS" else "FAIL", "${qjs.exists()} $qOut")
        for (m in listOf("tvs@4", "auto@4", "tv@4", "vr@4")) {
            val t0 = System.currentTimeMillis()
            val lines = ArrayDeque<String>()
            try {
                val info = withTimeout(200_000) { Graph.engine.info("https://www.youtube.com/watch?v=dQw4w9WgXcQ", Platform.YOUTUBE, m, 180) }
                val ta = (System.currentTimeMillis() - t0) / 1000
                val id = "probe-" + m.replace('@', '_')
                Graph.engine.deleteWork(id)
                val r = withTimeout(300_000) {
                    Graph.engine.download(id, info.url, Platform.YOUTUBE, Choice("mp4", "360"), 0, m, info.infoPath, 0, false) { _, _, l ->
                        synchronized(lines) { lines.addLast(l); if (lines.size > 12) lines.removeFirst() }
                    }
                }
                T.report("probe_$m", "PASS", "analyze=${ta}s heights=${info.heights.size} total=${(System.currentTimeMillis() - t0) / 1000}s file=${r.main.length()}")
            } catch (e: Throwable) {
                val tail = synchronized(lines) { lines.joinToString(" | ") }
                T.report("probe_$m", "FAIL", "after ${(System.currentTimeMillis() - t0) / 1000}s: ${e.javaClass.simpleName} ${e.message?.take(300)} || last lines: ${tail.take(600)}")
            }
        }
        Unit
    }
}
