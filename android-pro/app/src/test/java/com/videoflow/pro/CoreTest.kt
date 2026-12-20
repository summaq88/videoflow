package com.videoflow.pro

import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.ErrorKind
import com.videoflow.pro.core.Errors
import com.videoflow.pro.core.Formats
import com.videoflow.pro.core.LinkResult
import com.videoflow.pro.core.Links
import com.videoflow.pro.core.Platform
import com.videoflow.pro.core.Progress
import com.videoflow.pro.core.ProgressLine
import com.videoflow.pro.engine.Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    private fun ok(s: String) = Links.parse(s) as LinkResult.Ok
    private fun bad(s: String) = (Links.parse(s) as LinkResult.Bad).reason

    @Test fun youtubeVariantsNormalised() {
        assertEquals("https://www.youtube.com/watch?v=abcDEF12345", ok("https://youtube.com/shorts/abcDEF12345?si=xyz").url)
        assertEquals("https://www.youtube.com/watch?v=abcDEF12345", ok("https://youtu.be/abcDEF12345?si=xyz").url)
        assertEquals("https://www.youtube.com/watch?v=abcDEF12345", ok("https://m.youtube.com/watch?v=abcDEF12345&feature=share").url)
        assertEquals(Platform.YOUTUBE, ok("youtube.com/live/abcDEF12345").platform)
    }

    @Test fun trackingRemovedOtherParamsKept() {
        val r = ok("https://www.instagram.com/reel/Chunk8-jurw/?igsh=MTc4&utm_source=ig_web&x=1")
        assertEquals("https://www.instagram.com/reel/Chunk8-jurw/?x=1", r.url)
        assertEquals(Platform.INSTAGRAM, r.platform)
    }

    @Test fun platformDetection() {
        assertEquals(Platform.TIKTOK, ok("https://vm.tiktok.com/ZMabc/").platform)
        assertEquals(Platform.FACEBOOK, ok("https://fb.watch/abc/").platform)
        assertEquals(Platform.X, ok("https://x.com/a/status/1").platform)
        assertEquals(Platform.X, ok("https://twitter.com/a/status/1").platform)
        assertEquals(Platform.VIMEO, ok("https://vimeo.com/76979871").platform)
        assertEquals(Platform.PINTEREST, ok("https://pin.it/abc").platform)
        assertEquals(Platform.PINTEREST, ok("https://www.pinterest.co.uk/pin/1/").platform)
        assertEquals(Platform.DIRECT, ok("https://example.com/files/clip.mp4").platform)
        assertEquals(Platform.OTHER, ok("https://example.com/watch/123").platform)
    }

    @Test fun extractsLinkFromSharedText() {
        assertEquals("https://youtu.be/abcDEF12345", Links.extract("Check this out! https://youtu.be/abcDEF12345."))
        assertEquals("https://vt.tiktok.com/ZS123/", Links.extract("TikTok · Cool video https://vt.tiktok.com/ZS123/ via @app"))
        assertNull(Links.extract("no link here"))
    }

    @Test fun rejectsUnsafeLinks() {
        assertEquals(LinkResult.Reason.EMPTY, bad(""))
        assertEquals(LinkResult.Reason.NOT_A_LINK, bad("hello world"))
        assertEquals(LinkResult.Reason.SCHEME, bad("ftp://example.com/a.mp4"))
        assertEquals(LinkResult.Reason.SCHEME, bad("file:///sdcard/a.mp4"))
        assertEquals(LinkResult.Reason.CREDENTIALS, bad("https://user:pass@example.com/a.mp4"))
        assertEquals(LinkResult.Reason.LOCAL_ADDRESS, bad("http://192.168.1.10/a.mp4"))
        assertEquals(LinkResult.Reason.LOCAL_ADDRESS, bad("http://127.0.0.1:8080/a"))
        assertEquals(LinkResult.Reason.LOCAL_ADDRESS, bad("http://169.254.169.254/latest/meta-data"))
        assertEquals(LinkResult.Reason.LOCAL_ADDRESS, bad("http://localhost/a"))
        assertEquals(LinkResult.Reason.LOCAL_ADDRESS, bad("http://[::1]/a"))
        assertEquals(LinkResult.Reason.TOO_LONG, bad("https://example.com/" + "a".repeat(3000)))
        assertFalse(Links.isLocalHost("8.8.8.8"))
    }

    @Test fun facebookShortLinks() {
        assertTrue(Links.isFacebookShortLink("https://www.facebook.com/share/v/1ABC/"))
        assertTrue(Links.isFacebookShortLink("https://fb.watch/xyz/"))
        assertFalse(Links.isFacebookShortLink("https://www.facebook.com/watch/?v=123"))
    }
}

class FormatsTest {
    @Test fun resolvesToAvailableQuality() {
        val av = listOf(1080, 720, 480, 360)
        assertEquals("720", Formats.resolveQuality("720", av))
        assertEquals("1080", Formats.resolveQuality("2160", av))
        assertEquals("360", Formats.resolveQuality("240", listOf(1080, 720, 360)))
        assertEquals("best", Formats.resolveQuality("best", av))
        assertEquals("best", Formats.resolveQuality("720", emptyList()))
    }

    @Test fun selectors() {
        assertEquals("ba/b", Formats.selector(Choice("mp3", "audio")))
        assertTrue(Formats.selector(Choice("m4a", "audio")).startsWith("ba[ext=m4a]"))
        assertTrue(Formats.selector(Choice("mp4", "720")).startsWith("bv*[height<=720][ext=mp4]+ba[ext=m4a]"))
        assertTrue(Formats.selector(Choice("webm", "best")).startsWith("bv*[ext=webm]+ba[ext=webm]"))
        assertTrue(Formats.selector(Choice("mp4", "1080"), singleFile = true).startsWith("b[height<=1080][ext=mp4]"))
        assertTrue(Formats.containerOptions(Choice("mp3", "audio")).any { it.first == "--audio-format" && it.second == "mp3" })
    }

    @Test fun safeNames() {
        assertEquals("a_b_c.mp4", Formats.safeFileName("a/b:c.mp4"))
        assertEquals("video", Formats.safeFileName("   "))
        assertEquals("Clip 720p.mp4", Formats.safeFileName("Clip   720p.mp4"))
        assertEquals(124, Formats.safeFileName("x".repeat(300) + ".mp4").length)
        assertEquals("video/mp4", Formats.mimeOf("a.MP4"))
        assertEquals("audio/mpeg", Formats.mimeOf("a.mp3"))
    }
}

class ProgressTest {
    @Test fun parsesDownloadLine() {
        val p = Progress.parse("[download]  45.3% of ~  12.34MiB at    2.10MiB/s ETA 00:12 (frag 3/9)")
        assertEquals(ProgressLine.Phase.DOWNLOAD, p.phase)
        assertEquals(45.3f, p.percent!!, 0.01f)
        assertEquals((12.34 * 1048576).toLong(), p.totalBytes)
        assertEquals((2.10 * 1048576).toLong(), p.speedBps)
        assertEquals(12L, p.etaSec)
    }

    @Test fun parsesHoursAndProcessing() {
        assertEquals(3723L, Progress.parse("[download]   1.0% of 2.00GiB at 1.00KiB/s ETA 01:02:03").etaSec)
        assertEquals(ProgressLine.Phase.PROCESSING, Progress.parse("[Merger] Merging formats into \"a.mp4\"").phase)
        assertEquals(ProgressLine.Phase.PROCESSING, Progress.parse("[ExtractAudio] Destination: a.mp3").phase)
        assertEquals(ProgressLine.Phase.OTHER, Progress.parse("[youtube] abc: Downloading webpage").phase)
    }

    @Test fun humanFormats() {
        assertEquals("1.5 MB", Progress.humanBytes(1572864))
        assertEquals("1:05", Progress.humanDuration(65))
        assertEquals("1:01:05", Progress.humanDuration(3665))
    }
}

class ErrorsTest {
    @Test fun classifiesRealYtDlpMessages() {
        assertEquals(ErrorKind.BOT_CHECK, Errors.classify("ERROR: [youtube] jNQXAC9IVRw: Sign in to confirm you’re not a bot. This helps protect our community. Use --cookies-from-browser"))
        assertEquals(ErrorKind.AGE_RESTRICTED, Errors.classify("ERROR: [Instagram] DfFST4NufMP: This content isn't available to everyone: It can't be seen by certain audiences."))
        assertEquals(ErrorKind.IP_BLOCKED, Errors.classify("ERROR: [TikTok] 6748: Your IP address is blocked from accessing this post"))
        assertEquals(ErrorKind.LOGIN_REQUIRED, Errors.classify("ERROR: [facebook] 274175099429670: This video is only available for registered users. Use --cookies"))
        assertEquals(ErrorKind.LOGIN_REQUIRED, Errors.classify("ERROR: [vimeo] 33951933: The web client only works when logged-in. Use --cookies"))
        assertEquals(ErrorKind.PRIVATE, Errors.classify("ERROR: [youtube] abc: Private video. Sign in if you've been granted access to this video"))
        assertEquals(ErrorKind.UNSUPPORTED, Errors.classify("ERROR: Unsupported URL: https://example.com/"))
        assertEquals(ErrorKind.DRM, Errors.classify("ERROR: [generic] This video is DRM protected"))
        assertEquals(ErrorKind.NETWORK, Errors.classify("ERROR: Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>"))
        assertEquals(ErrorKind.FORBIDDEN_403, Errors.classify("ERROR: unable to download video data: HTTP Error 403: Forbidden"))
        assertEquals(ErrorKind.RATE_LIMITED, Errors.classify("ERROR: HTTP Error 429: Too Many Requests"))
        assertEquals(ErrorKind.LIVE, Errors.classify("ERROR: [youtube] x: This live event will begin in 3 hours."))
    }

    @Test fun detailIsShort() {
        assertEquals("Private video. Sign in if you've been granted access to this video", Errors.detail("ERROR: [youtube] abc: Private video. Sign in if you've been granted access to this video"))
    }
}

class ParseInfoTest {
    @Test fun parsesQualitiesAndPlaylists() {
        val json = """{"id":"x1","title":"Clip","uploader":"Me","duration":12.5,"thumbnail":"https://i/x.jpg","extractor_key":"Youtube",
            "formats":[{"vcodec":"avc1","acodec":"none","height":1080},{"vcodec":"vp9","acodec":"none","height":720},
            {"vcodec":"avc1","acodec":"none","height":720},{"vcodec":"none","acodec":"mp4a.40.2"}]}"""
        val i = Engine.parseInfo(json, "u", Platform.YOUTUBE, null, "fast")
        assertEquals(listOf(1080, 720), i.heights)
        assertTrue(i.hasAudio && i.hasVideo)
        assertEquals(12L, i.durationSec)
        assertEquals("Clip", i.title)

        val pl = """{"_type":"playlist","entries":[{"id":"a","title":"First","formats":[{"vcodec":"h264","acodec":"aac","height":640}]}]}"""
        val p = Engine.parseInfo(pl, "u", Platform.INSTAGRAM, null, "fast")
        assertEquals("First", p.title); assertEquals(listOf(640), p.heights)

        val direct = """{"id":"f","title":"file","formats":[{"url":"https://e/f.mp4","ext":"mp4"}]}"""
        val d = Engine.parseInfo(direct, "u", Platform.DIRECT, null, "fast")
        assertTrue(d.hasVideo); assertTrue(d.heights.isEmpty())
    }
}

class YoutubeMethodsTest {
    @Test fun orderAndFallback() {
        assertEquals(listOf("asl@4", "def@4", "and@4", "vr@4", "tv@4"), Engine.methodOrder(false))
        assertEquals(8, Engine.methodOrder(true).size)
        assertEquals("asl@4", Engine.normalizeMode("fast"))
        assertEquals("def@4", Engine.normalizeMode("full"))
        assertEquals("asl@4", Engine.normalizeMode("tvs@4"))
        assertEquals("def@6", Engine.normalizeMode("auto@6"))
        val o = Engine.methodOrder(true)
        assertEquals("def@4", Engine.nextMethod(o, "def@4", 0))
        assertEquals("asl@6", Engine.nextMethod(o, "def@4", 1))
        assertEquals("def@6", Engine.nextMethod(o, "def@4", 2))
        // Wi-Fi and mobile data mode: the two best methods are retried over mobile data right after Wi-Fi.
        val c = Engine.methodOrder(false, cell = true)
        assertEquals(listOf("asl@4", "def@4", "asl@4c", "def@4c", "and@4", "vr@4", "tv@4", "and@4c"), c)
        assertTrue(Engine.isCell("asl@4c")); assertFalse(Engine.isCell("asl@4")); assertFalse(Engine.isCell("tvc"))
        assertEquals("asl@4c", Engine.normalizeMode("asl@4c"))
        assertTrue(Engine.CELL_ORDER.all { Engine.isCell(it) })
        assertEquals("def@4c", Engine.nextMethod(Engine.CELL_ORDER, "asl@4c", 1))
        assertTrue(Engine.isMethodProblem(ErrorKind.BOT_CHECK))
        assertFalse(Engine.isMethodProblem(ErrorKind.PRIVATE))
    }
}

class DiagLogTest {
    @Test fun secretsRemoved() {
        val r = com.videoflow.pro.work.DiagLog.redact("proxy http://v4c:Xy9_abc@127.0.0.1:4242 Cookie: SID=abc; sessionid=123&x=1 Authorization: Bearer eyJhbGci.x.y token=zzz")
        assertFalse(r, r.contains("Xy9_abc")); assertFalse(r, r.contains("eyJhbGci")); assertFalse(r, r.contains("123")); assertFalse(r, r.contains("zzz"))
        assertTrue(r, r.contains("127.0.0.1"))
    }
}

class HappyEyeballsTest {
    private val v4a = java.net.InetAddress.getByAddress("h", byteArrayOf(10, 0, 0, 1))
    private val v4b = java.net.InetAddress.getByAddress("h", byteArrayOf(10, 0, 0, 2))
    private val v6a = java.net.InetAddress.getByAddress("h", ByteArray(16) { if (it == 15) 1 else 0x20 })

    @Test fun interleavesFamilies() {
        val o = com.videoflow.pro.net.HappyEyeballs().order(listOf(v4a, v4b, v6a), firstV4 = true)
        assertEquals(listOf(v4a, v6a, v4b), o)
    }

    @Test fun brokenIpv4DoesNotBlock() {
        val he = com.videoflow.pro.net.HappyEyeballs(stagger = 250, attemptTimeoutMs = 6000)
        val t0 = System.currentTimeMillis()
        // IPv4 hangs for 6 s (like a broken route), IPv6 answers in 50 ms.
        val r = he.connect("youtube.com", listOf(v4a, v4b, v6a), true, open = { a, _ ->
            if (a is java.net.Inet4Address) { Thread.sleep(6000); throw java.io.IOException("timeout") } else { Thread.sleep(50); "v6" }
        }, close = { })
        val ms = System.currentTimeMillis() - t0
        assertEquals("v6", r)
        assertTrue("took $ms ms", ms < 1500)
        // remembered: next time IPv6 goes first and wins immediately
        val t1 = System.currentTimeMillis()
        he.connect("youtube.com", listOf(v4a, v6a), true, open = { a, _ -> if (a is java.net.Inet4Address) { Thread.sleep(6000); throw java.io.IOException() } else "v6" }, close = { })
        assertTrue(System.currentTimeMillis() - t1 < 300)
    }

    @Test fun fastFailureMovesOnImmediately() {
        val he = com.videoflow.pro.net.HappyEyeballs(stagger = 2000)
        val t0 = System.currentTimeMillis()
        val r = he.connect("x", listOf(v4a, v6a), true, open = { a, _ -> if (a is java.net.Inet4Address) throw java.io.IOException("refused") else "ok" }, close = { })
        assertEquals("ok", r); assertTrue(System.currentTimeMillis() - t0 < 1000)
    }

    @Test fun allFailReturnsNull() {
        val r = com.videoflow.pro.net.HappyEyeballs().connect("x", listOf(v4a, v6a), true, open = { _, _ -> throw java.io.IOException("no") }, close = { })
        assertNull(r)
    }
}
