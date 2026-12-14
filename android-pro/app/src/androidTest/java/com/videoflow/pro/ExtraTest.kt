package com.videoflow.pro

import android.net.Uri
import android.webkit.CookieManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.Formats
import com.videoflow.pro.core.LinkResult
import com.videoflow.pro.core.Links
import com.videoflow.pro.core.Platform
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.NetMode
import com.videoflow.pro.data.SaveLocation
import com.videoflow.pro.work.EnqueueResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ExtraTest {
    private fun run(name: String, block: suspend () -> String) = runBlocking {
        try { T.report(name, "PASS", block()) }
        catch (e: org.junit.internal.AssumptionViolatedException) { throw e }
        catch (e: Throwable) { T.report(name, "FAIL", e.toString().take(500)); throw e }
    }

    @Test fun x01_accountsEncryptedWithKeystore() = run("accounts_keystore") {
        val acc = Graph.accounts
        acc.signOutAll()
        val site = acc.site(Platform.INSTAGRAM)!!
        val secret = "TEST-SESSION-" + System.nanoTime()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val cm = CookieManager.getInstance()
            cm.setCookie(site.homeUrl, "sessionid=$secret; Domain=.instagram.com; Path=/; Secure")
            cm.setCookie(site.homeUrl, "csrftoken=abc; Domain=.instagram.com; Path=/; Secure")
            cm.flush()
        }
        var captured = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync { captured = acc.captureFromWebView(site); acc.wipeWebView() }
        assertTrue("session not captured", captured)
        assertTrue(acc.isSignedIn(Platform.INSTAGRAM))
        val store = File(T.ctx.noBackupFilesDir, "accounts.enc")
        assertTrue(store.exists())
        assertFalse("session stored in plain text", String(store.readBytes(), Charsets.ISO_8859_1).contains(secret))
        var webviewCookie: String? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { webviewCookie = CookieManager.getInstance().getCookie(site.homeUrl) }
        assertTrue("WebView still holds the session", webviewCookie == null || !webviewCookie!!.contains(secret))
        val tmp = acc.tempCookieFile(Platform.INSTAGRAM, "t1")
        assertNotNull(tmp); assertTrue(tmp!!.readText().contains("sessionid\t$secret")); tmp.delete()
        assertNull("cookies offered to another site", acc.tempCookieFile(Platform.TIKTOK, "t2"))
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue("key not in Android Keystore", ks.containsAlias("videoflow_accounts_v1"))
        acc.signOut(Platform.INSTAGRAM)
        assertFalse(acc.isSignedIn(Platform.INSTAGRAM)); assertFalse(store.exists())
        "session captured from the sign-in WebView, AES-GCM encrypted with an Android Keystore key, WebView copy wiped, cookie file only for that site, sign-out removes it"
    }

    @Test fun x02_renameAndDelete() = run("rename_delete") {
        T.baseline()
        val it = T.enqueueDirect(T.SMALL)
        val done = T.waitState(it.id, 180_000, DlState.COMPLETED, DlState.FAILED)
        assertEquals(DlState.COMPLETED, done?.state)
        assertTrue("rename failed", Graph.repo.rename(it.id, "My renamed clip"))
        val renamed = T.item(it.id)!!
        assertEquals("My renamed clip.mp4", renamed.fileName)
        assertEquals("My renamed clip.mp4", Graph.publisher.queryName(Uri.parse(renamed.fileUri)))
        Graph.repo.remove(it.id, deleteFile = true)
        assertNull(T.item(it.id))
        assertFalse("file still exists", Graph.publisher.exists(Uri.parse(renamed.fileUri)))
        "renamed in MediaStore to ${renamed.fileName}; delete removed the file and the entry"
    }

    @Test fun x03_moviesLocation() = run("save_location_movies") {
        T.baseline()
        T.settings { it.copy(location = SaveLocation.MOVIES) }
        val it = T.enqueueDirect(T.SMALL)
        val done = T.waitState(it.id, 180_000, DlState.COMPLETED, DlState.FAILED)
        T.settings { it.copy(location = SaveLocation.DOWNLOADS) }
        assertEquals(DlState.COMPLETED, done?.state)
        val rel = T.relPath(Uri.parse(done!!.fileUri))
        assertEquals("Movies/VideoFlow/", rel)
        "saved to $rel"
    }

    @Test fun x04_maxSimultaneousDownloads() = run("max_simultaneous") {
        T.baseline()
        T.settings { it.copy(maxConcurrent = 1, speedLimitKb = 300) }
        val a = T.enqueueDirect(T.MEDIUM, analyze = false)
        val b = T.enqueueDirect(T.SMALL, analyze = false)
        assertTrue(T.waitUntil(90_000) { T.item(a.id)?.state == DlState.DOWNLOADING || T.item(b.id)?.state == DlState.DOWNLOADING })
        var both = false
        T.waitUntil(15_000) { both = T.item(a.id)?.state == DlState.DOWNLOADING && T.item(b.id)?.state == DlState.DOWNLOADING; both }
        assertFalse("two downloads ran with limit 1", both)
        assertEquals(DlState.COMPLETED, T.waitState(a.id, 240_000, DlState.COMPLETED, DlState.FAILED)?.state)
        assertEquals(DlState.COMPLETED, T.waitState(b.id, 240_000, DlState.COMPLETED, DlState.FAILED)?.state)
        T.settings { it.copy(maxConcurrent = 2, speedLimitKb = 0) }
        "with limit 1 the second download waited in the queue, then both completed"
    }

    @Test fun x05_speedLimit() = run("speed_limit") {
        T.baseline()
        T.settings { it.copy(speedLimitKb = 256) }
        val it = T.enqueueDirect(T.MEDIUM)
        T.waitUntil(60_000) { T.item(it.id)?.state == DlState.DOWNLOADING }
        val t0 = System.currentTimeMillis()
        val done = T.waitState(it.id, 240_000, DlState.COMPLETED, DlState.FAILED)
        val secs = (System.currentTimeMillis() - t0) / 1000.0
        T.settings { it.copy(speedLimitKb = 0) }
        assertEquals(DlState.COMPLETED, done?.state)
        val kbps = done!!.fileSize / 1024.0 / secs
        assertTrue("limit not applied: ${kbps.toInt()} KB/s", kbps < 330)
        "5 MB at 256 KB/s limit took ${secs.toInt()} s (~${kbps.toInt()} KB/s)"
    }

    @Test fun x06_formatsAndSubtitles() = run("formats_webm_m4a_subtitles") {
        T.baseline()
        T.settings { it.copy(subtitles = true) }
        val url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        val ok = Links.parse(url) as LinkResult.Ok
        val info = Graph.engine.analyze(ok.url, ok.platform)
        val results = mutableListOf<String>()
        for (c in listOf(Choice("webm", Formats.resolveQuality("360", info.heights)), Choice("m4a", "audio"))) {
            val r = Graph.repo.enqueue(info.url, info.platform, c, info, force = true) as EnqueueResult.Added
            val d = T.waitState(r.item.id, 420_000, DlState.COMPLETED, DlState.FAILED)
            assertEquals("${c.format}: ${d?.error} ${d?.errorDetail}", DlState.COMPLETED, d?.state)
            T.verifyMedia(Uri.parse(d!!.fileUri), 50_000)
            results += "${c.format}=${d.fileName?.substringAfterLast('.')} ${d.fileSize}B subs=${d.extraUris?.lines()?.size ?: 0}"
            if (c.format == "webm") assertTrue("no subtitle file saved", !d.extraUris.isNullOrBlank())
        }
        T.settings { it.copy(subtitles = false) }
        results.joinToString("; ")
    }

    @Test fun x07_clearHistoryKeepsFiles() = run("clear_history") {
        T.baseline()
        val done = Graph.dao.all().firstOrNull { it.state == DlState.COMPLETED }
            ?: T.enqueueDirect(T.SMALL).let { x -> T.waitState(x.id, 180_000, DlState.COMPLETED)!! }
        Graph.repo.clearHistory()
        assertTrue(Graph.dao.all().none { it.state == DlState.COMPLETED || it.state == DlState.FAILED })
        assertTrue("file was deleted", Graph.publisher.exists(Uri.parse(done.fileUri)))
        "history cleared, files kept"
    }

    // ---- roaming: the shell script toggles the emulator's roaming state between these ----
    @Test fun r1_prepareMobileOnlyNoRoaming() = runBlocking {
        T.baseline(); T.wifi(false)
        T.settings { it.copy(netMode = NetMode.MOBILE_ONLY, allowRoaming = false) }
        Unit
    }

    @Test fun r2_blockedWhileRoaming() = run("roaming_blocked") {
        T.settings { it.copy(netMode = NetMode.MOBILE_ONLY, allowRoaming = false) }
        T.wifi(false)
        kotlinx.coroutines.delay(5000)
        Graph.policy.recompute()
        val cm = T.ctx.getSystemService(android.net.ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val cellRoaming = cm.allNetworks.mapNotNull { cm.getNetworkCapabilities(it) }
            .any { it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) && !it.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) }
        if (!cellRoaming) {
            T.settings { it.copy(netMode = NetMode.ANY) }; T.wifi(true)
            T.report("roaming_blocked", "UNTESTED", "the emulator could not put the mobile network into a roaming state Android recognises (NOT_ROAMING still set)")
            org.junit.Assume.assumeTrue("emulator cannot simulate roaming", false)
        }
        val a = Graph.policy.allowed.value
        assertNull("mobile data allowed while roaming with roaming off: $a", a)
        T.settings { it.copy(allowRoaming = true) }
        assertTrue("not allowed even with roaming on", T.waitUntil(20_000) { Graph.policy.allowed.value?.roaming == true })
        T.settings { it.copy(allowRoaming = false, netMode = NetMode.ANY) }
        T.wifi(true)
        "roaming network refused with 'Allow roaming' off, accepted with it on"
    }
}
