package com.videoflow.pro

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Diagnostic: where does YouTube extraction stop on Android? Records yt-dlp's own step-by-step output. */
@RunWith(AndroidJUnit4::class)
class YoutubeProbeTest {
    @Test fun probe() = runBlocking {
        T.baseline()
        Graph.engine.awaitReady()
        try { Graph.engine.update(force = true) } catch (_: Exception) { }
        val url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        data class V(val name: String, val clients: String, val proxy: Boolean, val remote: Boolean, val js: Boolean)
        val variants = listOf(
            V("tvs_proxy_remote_js", "tv_simply", true, true, true),
            V("tvs_noproxy_remote_js", "tv_simply", false, true, true),
            V("tvs_proxy_bundled_js", "tv_simply", true, false, true),
            V("tvs_noproxy_bundled_js", "tv_simply", false, false, true),
            V("tvs_proxy_nojs", "tv_simply", true, false, false),
            V("default_noproxy_bundled_js", "default", false, false, true),
        )
        for (v in variants) {
            val lines = ArrayList<String>()
            val t0 = System.currentTimeMillis()
            val res = try {
                val out = Graph.engine.probeRaw(url, v.clients, v.proxy, v.remote, v.js, { l -> synchronized(lines) { lines.add(l) } }, 150)
                "OK " + out.lines().filter { it.contains("format") || it.contains("jsc") || it.contains("challenge") }.take(5).joinToString(" | ")
            } catch (e: Throwable) { "ERR ${e.message?.take(300)}" }
            val secs = (System.currentTimeMillis() - t0) / 1000
            val tail = synchronized(lines) { lines.takeLast(10).joinToString(" | ") }
            T.report("probe_${v.name}", if (res.startsWith("OK")) "PASS" else "FAIL", "${secs}s $res || last lines: ${tail.take(900)}")
        }
        Unit
    }
}
