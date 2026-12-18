package com.videoflow.pro

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.Platform
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith

/** Diagnostic: every YouTube method on the device – analysis + a real 360p download – and the full app cascade. */
@RunWith(AndroidJUnit4::class)
class YoutubeProbeTest {
    @Test fun probe() = runBlocking {
        T.baseline()
        Graph.engine.awaitReady()
        try { Graph.engine.update(force = true) } catch (_: Exception) { }
        T.report("probe_engine", "INFO", "version=${Graph.engine.version()} order=${Graph.engine.youtubeMethods()}")
        val url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        for (m in listOf("asl@4", "and@4", "def@4", "vr@4")) {
            val t0 = System.currentTimeMillis()
            try {
                val info = withTimeout(90_000) { Graph.engine.info(url, Platform.YOUTUBE, m, 80) }
                val id = "probe-" + m.replace('@', '_'); Graph.engine.deleteWork(id)
                val r = withTimeout(240_000) { Graph.engine.download(id, info.url, Platform.YOUTUBE, Choice("mp4", "360"), 0, m, info.infoPath, 0, false) { _, _, _ -> } }
                T.report("probe_$m", "PASS", "qualities=${info.heights} ${(System.currentTimeMillis() - t0) / 1000}s file=${r.main.length()} ${r.main.name.takeLast(30)}")
            } catch (e: Throwable) {
                T.report("probe_$m", "FAIL", "after ${(System.currentTimeMillis() - t0) / 1000}s: ${e.message?.take(250)}")
            }
        }
        val t0 = System.currentTimeMillis()
        try {
            val info = Graph.engine.analyze(url, Platform.YOUTUBE)
            T.report("probe_cascade", "PASS", "analyze picked ${info.mode} in ${(System.currentTimeMillis() - t0) / 1000}s, qualities=${info.heights}")
        } catch (e: Throwable) { T.report("probe_cascade", "FAIL", e.message?.take(250) ?: "") }
        Unit
    }
}
