package com.videoflow.pro.core

import java.net.IDN
import java.net.URI
import java.net.URLDecoder

/** Platforms VideoFlow recognises from a link. Anything else goes to yt-dlp's generic extractor. */
enum class Platform(val label: String, val color: Long, val loginSite: Boolean = false) {
    YOUTUBE("YouTube", 0xFFFF0033),
    INSTAGRAM("Instagram", 0xFFE1306C, loginSite = true),
    TIKTOK("TikTok", 0xFF25F4EE, loginSite = true),
    FACEBOOK("Facebook", 0xFF1877F2, loginSite = true),
    X("X", 0xFF8899A6, loginSite = true),
    VIMEO("Vimeo", 0xFF1AB7EA, loginSite = true),
    PINTEREST("Pinterest", 0xFFE60023),
    REDDIT("Reddit", 0xFFFF4500),
    SNAPCHAT("Snapchat", 0xFFFFC800),
    DAILYMOTION("Dailymotion", 0xFF0066DC),
    TWITCH("Twitch", 0xFF9146FF),
    DIRECT("Direct link", 0xFF14B8A6),
    OTHER("Web", 0xFF7C3AED);

    companion object {
        fun of(name: String?): Platform = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

sealed class LinkResult {
    data class Ok(val url: String, val platform: Platform, val host: String) : LinkResult()
    data class Bad(val reason: Reason) : LinkResult()
    enum class Reason { EMPTY, NOT_A_LINK, TOO_LONG, SCHEME, CREDENTIALS, LOCAL_ADDRESS }
}

object Links {
    private val MEDIA_EXT = Regex("""\.(mp4|m4v|webm|mkv|mov|mp3|m4a|ogg|opus|wav|flac|m3u8|mpd|3gp|avi|ts)$""", RegexOption.IGNORE_CASE)
    private val URL_IN_TEXT = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val TRACKING = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "si", "feature", "igsh", "igshid",
        "fbclid", "gclid", "ref", "ref_src", "ref_url", "is_from_webapp", "sender_device", "share_id", "mibextid",
        "pp", "rdid", "share_app_id", "_r", "_t", "s"
    )

    /** Picks the first link out of shared text such as "Look at this! https://youtu.be/abc via @app". */
    fun extract(text: String?): String? {
        if (text.isNullOrBlank()) return null
        URL_IN_TEXT.find(text)?.let { return it.value.trimEnd('.', ',', ')', ']', '!', '?', ';') }
        val t = text.trim()
        if (t.contains(' ')) return null
        if (Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://\S+$""").matches(t)) return t
        return if (Regex("""^[\w-]+(\.[\w-]+)+(:\d+)?(/.*)?$""").matches(t)) t else null
    }

    fun platformOf(host: String, path: String = ""): Platform {
        val h = host.lowercase().removePrefix("www.").removePrefix("m.").removePrefix("mobile.")
        fun on(vararg d: String) = d.any { h == it || h.endsWith(".$it") }
        return when {
            on("youtube.com", "youtu.be", "youtube-nocookie.com") -> Platform.YOUTUBE
            on("instagram.com", "instagr.am") -> Platform.INSTAGRAM
            on("tiktok.com") -> Platform.TIKTOK
            on("facebook.com", "fb.watch", "fb.com") -> Platform.FACEBOOK
            on("twitter.com", "x.com") -> Platform.X
            on("vimeo.com") -> Platform.VIMEO
            on("pinterest.com", "pin.it") || Regex("""(^|\.)pinterest\.[a-z.]+$""").containsMatchIn(h) -> Platform.PINTEREST
            on("reddit.com", "redd.it") -> Platform.REDDIT
            on("snapchat.com") -> Platform.SNAPCHAT
            on("dailymotion.com", "dai.ly") -> Platform.DAILYMOTION
            on("twitch.tv") -> Platform.TWITCH
            MEDIA_EXT.containsMatchIn(path) -> Platform.DIRECT
            else -> Platform.OTHER
        }
    }

    /** Validates and normalises a pasted or shared link. No network access. */
    fun parse(input: String?): LinkResult {
        val raw0 = extract(input) ?: return LinkResult.Bad(
            if (input.isNullOrBlank()) LinkResult.Reason.EMPTY else LinkResult.Reason.NOT_A_LINK
        )
        if (raw0.length > 2048) return LinkResult.Bad(LinkResult.Reason.TOO_LONG)
        val raw = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(raw0)) raw0 else "https://$raw0"
        val uri = try { URI(raw.replace(" ", "%20")) } catch (e: Exception) { return LinkResult.Bad(LinkResult.Reason.NOT_A_LINK) }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return LinkResult.Bad(LinkResult.Reason.SCHEME)
        if (uri.rawUserInfo != null) return LinkResult.Bad(LinkResult.Reason.CREDENTIALS)
        val rawHost = uri.host ?: ""
        val host = if (rawHost.startsWith("[")) rawHost.lowercase() else try { IDN.toASCII(rawHost).lowercase() } catch (e: Exception) { "" }
        if (host.isNotEmpty() && isLocalHost(host)) return LinkResult.Bad(LinkResult.Reason.LOCAL_ADDRESS)
        if (host.isEmpty() || !host.contains('.')) return LinkResult.Bad(LinkResult.Reason.NOT_A_LINK)
        val path = uri.rawPath ?: ""
        val platform = platformOf(host, path)

        // YouTube: Shorts / live / embed / youtu.be → canonical watch URL
        if (platform == Platform.YOUTUBE) {
            val id = when {
                host.endsWith("youtu.be") -> path.trim('/').substringBefore('/')
                else -> Regex("""^/(shorts|live|embed|v)/([\w-]{6,})""").find(path)?.groupValues?.get(2)
                    ?: query(uri)["v"]
            }
            if (!id.isNullOrBlank() && Regex("""^[\w-]{6,}$""").matches(id)) {
                return LinkResult.Ok("https://www.youtube.com/watch?v=$id", platform, host)
            }
        }
        // Remove tracking parameters, keep everything else
        val kept = (uri.rawQuery ?: "").split('&').filter { it.isNotEmpty() }.filter {
            val k = URLDecoder.decode(it.substringBefore('='), "UTF-8").lowercase()
            k !in TRACKING && !k.startsWith("utm_")
        }
        val port = if (uri.port != -1) ":${uri.port}" else ""
        val clean = buildString {
            append(scheme).append("://").append(host).append(port).append(path.ifEmpty { "/" })
            if (kept.isNotEmpty()) append('?').append(kept.joinToString("&"))
        }
        return LinkResult.Ok(clean, platform, host)
    }

    private fun query(uri: URI): Map<String, String> = (uri.rawQuery ?: "").split('&').mapNotNull {
        val k = it.substringBefore('=', "")
        if (k.isEmpty()) null else URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
    }.toMap()

    /** Literal private / loopback / link-local addresses and local names are refused. */
    fun isLocalHost(host: String): Boolean {
        val h = host.trim('[', ']').lowercase()
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal") || h.endsWith(".lan")) return true
        val v4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").find(h)
        if (v4 != null) {
            val (a, b) = v4.destructured.let { it.component1().toInt() to it.component2().toInt() }
            return a == 0 || a == 10 || a == 127 || (a == 100 && b in 64..127) || (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) || (a == 192 && b == 168) || a >= 224
        }
        if (h.contains(':')) {
            return h == "::1" || h == "::" || h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe8") ||
                h.startsWith("fe9") || h.startsWith("fea") || h.startsWith("feb") || h.startsWith("::ffff:")
        }
        return false
    }

    /** Facebook share links (facebook.com/share/…, fb.watch) must be followed to the real post first. */
    fun isFacebookShortLink(url: String): Boolean = try {
        val u = URI(url)
        val h = (u.host ?: "").lowercase()
        h.endsWith("fb.watch") || ((h.endsWith("facebook.com") || h.endsWith("fb.com")) && (u.path ?: "").startsWith("/share/"))
    } catch (e: Exception) { false }
}
