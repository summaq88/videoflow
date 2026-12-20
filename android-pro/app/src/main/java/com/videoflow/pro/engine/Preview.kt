package com.videoflow.pro.engine

import com.videoflow.pro.core.Platform
import com.videoflow.pro.net.LocalProxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Instant preview (title, channel, thumbnail) in well under a second, using each site's public oEmbed endpoint
 * or the page's Open Graph tags. The full quality list comes later from yt-dlp, while the sheet is already open.
 * Requests go over the allowed network (Wi-Fi only / mobile only) like everything else.
 */
class Preview(private val proxy: LocalProxy) {
    data class Quick(val title: String, val author: String?, val thumbnail: String?)

    private fun enc(u: String) = URLEncoder.encode(u, "UTF-8")

    fun youtubeId(url: String): String? = Regex("""[?&]v=([\w-]{6,})""").find(url)?.groupValues?.get(1)

    private fun oembedUrl(url: String, p: Platform): String? = when (p) {
        Platform.YOUTUBE -> "https://www.youtube.com/oembed?format=json&url=${enc(url)}"
        Platform.VIMEO -> "https://vimeo.com/api/oembed.json?url=${enc(url)}"
        Platform.TIKTOK -> "https://www.tiktok.com/oembed?url=${enc(url)}"
        Platform.X -> "https://publish.twitter.com/oembed?omit_script=true&url=${enc(url)}"
        Platform.DAILYMOTION -> "https://www.dailymotion.com/services/oembed?format=json&url=${enc(url)}"
        Platform.REDDIT -> "https://www.reddit.com/oembed?url=${enc(url)}"
        else -> null
    }

    private fun get(url: String, maxBytes: Int): String? {
        val c = proxy.openConnection(url) ?: return null
        return try {
            c.connectTimeout = 3000; c.readTimeout = 3000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36")
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            if (c.responseCode !in 200..299) return null
            c.inputStream.use { inp ->
                val buf = ByteArray(maxBytes); var n = 0
                while (n < maxBytes) { val r = inp.read(buf, n, maxBytes - n); if (r < 0) break; n += r }
                String(buf, 0, n, Charsets.UTF_8)
            }
        } catch (e: Exception) { null } finally { c.disconnect() }
    }

    private fun meta(html: String, prop: String): String? =
        Regex("""<meta[^>]+(?:property|name)=["']$prop["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            ?: Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$prop["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")

    /** Never throws; returns null within ~4 s at worst. */
    suspend fun quick(url: String, p: Platform): Quick? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(4_000) {
            if (p == Platform.DIRECT) {
                val name = java.net.URLDecoder.decode(url.substringBefore('?').substringAfterLast('/'), "UTF-8")
                return@withTimeoutOrNull Quick(name.substringBeforeLast('.').ifBlank { "Video" }, null, null)
            }
            oembedUrl(url, p)?.let { o ->
                get(o, 64_000)?.let { body ->
                    try {
                        val j = JSONObject(body)
                        val title = j.optString("title").ifBlank {
                            // X returns the tweet as HTML only
                            Regex("""<p[^>]*>(.*?)</p>""").find(j.optString("html"))?.groupValues?.get(1)?.replace(Regex("<[^>]+>"), "")?.let(::unescape) ?: ""
                        }
                        val thumb = j.optString("thumbnail_url").ifBlank { null }
                            ?: youtubeId(url)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                        if (title.isNotBlank()) return@withTimeoutOrNull Quick(title.take(300), j.optString("author_name").ifBlank { null }, thumb)
                    } catch (_: Exception) { }
                }
            }
            // Open Graph tags from the page head (Facebook, Pinterest, Instagram when public, generic sites)
            get(url, 400_000)?.let { html ->
                val title = meta(html, "og:title") ?: meta(html, "twitter:title")
                    ?: Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
                if (!title.isNullOrBlank()) return@withTimeoutOrNull Quick(unescape(title.trim()).take(300), null, meta(html, "og:image")?.let(::unescape))
            }
            null
        }
    }
}
