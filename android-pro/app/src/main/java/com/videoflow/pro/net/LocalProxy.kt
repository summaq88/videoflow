package com.videoflow.pro.net

import android.util.Base64
import android.util.Log
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * A tiny HTTP/HTTPS (CONNECT) proxy on 127.0.0.1 that yt-dlp is pointed at.
 * Every outgoing connection is opened on the network NetworkPolicy allows (Wi-Fi only / mobile only / both),
 * so extraction, video, audio, subtitle and fragment requests all follow the user's connection setting —
 * even though yt-dlp runs as a separate process that Android can't bind to a network directly.
 * A random password stops other apps on the phone from using it.
 */
class LocalProxy(private val policy: NetworkPolicy) {
    /** The proxy user name picks the address family: "v4" = IPv4 first, "v6" = IPv6 first (other family as fallback). */
    enum class Family(val user: String) { V4("v4"), V6("v6") }
    private val pass = ByteArray(18).also { SecureRandom().nextBytes(it) }.let { Base64.encodeToString(it, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING) }
    /** A route: address family plus whether it goes over mobile data ("c") instead of the allowed network. */
    private data class Route(val family: Family, val cell: Boolean) { val user get() = family.user + if (cell) "c" else "" }
    private fun authFor(r: Route) = "Basic " + Base64.encodeToString("${r.user}:$pass".toByteArray(), Base64.NO_WRAP)
    private val auths = Family.entries.flatMap { listOf(Route(it, false), Route(it, true)) }.associateBy { authFor(it) }
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "vf-proxy").apply { isDaemon = true } }

    val wifiBytes = AtomicLong(0)
    val cellularBytes = AtomicLong(0)
    val otherBytes = AtomicLong(0)
    val refused = AtomicLong(0)

    @Synchronized
    fun url(family: Family = Family.V4, cell: Boolean = false): String {
        val s = server ?: start()
        return "http://${Route(family, cell).user}:$pass@127.0.0.1:${s.localPort}"
    }

    @Synchronized
    private fun start(): ServerSocket {
        val s = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        server = s
        pool.execute {
            while (!s.isClosed) {
                val c = try { s.accept() } catch (e: Exception) { break }
                pool.execute { handle(c) }
            }
        }
        Log.i(TAG, "listening on ${s.localPort}")
        return s
    }

    private fun counter(t: Transport) = when (t) { Transport.WIFI -> wifiBytes; Transport.CELLULAR -> cellularBytes; Transport.OTHER -> otherBytes }

    private fun readHead(input: InputStream): List<String>? {
        val lines = ArrayList<String>()
        val sb = StringBuilder()
        var total = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            total++
            if (total > 65536) return null
            if (b == '\n'.code) {
                val line = sb.toString().trimEnd('\r')
                if (line.isEmpty()) return lines
                lines.add(line); sb.setLength(0)
            } else sb.append(b.toChar())
        }
    }

    private fun handle(client: Socket) {
        client.use { c ->
            try {
                c.soTimeout = 60_000
                val cin = BufferedInputStream(c.getInputStream())
                val cout = c.getOutputStream()
                val head = readHead(cin) ?: return
                val reqLine = head.first()
                val headers = head.drop(1)
                val auth = headers.firstOrNull { it.startsWith("Proxy-Authorization:", true) }?.substringAfter(':')?.trim()
                val route = auths[auth]
                if (route == null) {
                    cout.write("HTTP/1.1 407 Proxy Authentication Required\r\nProxy-Authenticate: Basic realm=\"vf\"\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return
                }
                val parts = reqLine.split(' ')
                if (parts.size < 3) return
                val method = parts[0]
                val family = route.family
                val allowed = if (route.cell) (policy.cellNetwork() ?: run { policy.recompute(); policy.cellNetwork() })
                    else policy.allowed.value ?: run { policy.recompute(); policy.allowed.value }
                if (allowed == null) {
                    refused.incrementAndGet()
                    cout.write("HTTP/1.1 503 Service Unavailable\r\nX-VideoFlow: no-allowed-network\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return
                }
                val net = allowed.network
                if (method.equals("CONNECT", true)) {
                    val host = parts[1].substringBeforeLast(':')
                    val port = parts[1].substringAfterLast(':').toIntOrNull() ?: 443
                    val up = open(net, host, port, family) ?: run {
                        cout.write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return
                    }
                    up.use { u ->
                        cout.write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray()); cout.flush()
                        pipe(cin, cout, u, counter(allowed.transport))
                    }
                } else {
                    val target = java.net.URI(parts[1])
                    if (target.scheme != "http" || target.host == null) {
                        cout.write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return
                    }
                    val port = if (target.port > 0) target.port else 80
                    val up = open(net, target.host, port, family) ?: run {
                        cout.write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return
                    }
                    up.use { u ->
                        val path = (target.rawPath ?: "/").ifEmpty { "/" } + (target.rawQuery?.let { "?$it" } ?: "")
                        val sb = StringBuilder("$method $path ${parts[2]}\r\n")
                        headers.filterNot { it.startsWith("Proxy-", true) || it.startsWith("Connection:", true) || it.startsWith("Keep-Alive:", true) }
                            .forEach { sb.append(it).append("\r\n") }
                        sb.append("Connection: close\r\n\r\n")
                        u.getOutputStream().write(sb.toString().toByteArray())
                        pipe(cin, cout, u, counter(allowed.transport))
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "conn: ${e.message}")
            }
        }
    }

    private val eyeballs = HappyEyeballs()

    private fun open(net: android.net.Network, host: String, port: Int, family: Family): Socket? {
        return try {
            val t0 = System.currentTimeMillis()
            val all = net.getAllByName(host.trim('[', ']')).toList()
            // IPv4 is preferred for YouTube's bot check, but both families race so a slow one never blocks.
            val s = eyeballs.connect(host, all, family == Family.V4, open = { a, timeout ->
                val sock = net.socketFactory.createSocket()
                try { sock.connect(InetSocketAddress(a, port), timeout) } catch (e: Exception) { try { sock.close() } catch (_: Exception) { }; throw e }
                sock.soTimeout = 60_000; sock.tcpNoDelay = true
                sock
            }, close = { try { it.close() } catch (_: Exception) { } })
            val ms = System.currentTimeMillis() - t0
            if (ms > 1500) { Log.i(TAG, "slow connect $host ${ms} ms via ${s?.inetAddress}"); com.videoflow.pro.work.DiagLog.log("net", "slow connect $host ${ms} ms") }
            if (s == null) Log.d(TAG, "connect $host failed (${all.size} addresses)")
            s
        } catch (e: Exception) { Log.d(TAG, "dns $host: ${e.message}"); null }
    }

    private fun pipe(cin: InputStream, cout: OutputStream, up: Socket, count: AtomicLong) {
        val uin = up.getInputStream(); val uout = up.getOutputStream()
        val t = Thread({
            try {
                val buf = ByteArray(32 * 1024)
                while (true) { val n = cin.read(buf); if (n < 0) break; uout.write(buf, 0, n); count.addAndGet(n.toLong()) }
            } catch (_: Exception) { } finally { try { up.shutdownOutput() } catch (_: Exception) { } }
        }, "vf-proxy-up")
        t.isDaemon = true; t.start()
        try {
            val buf = ByteArray(64 * 1024)
            while (true) { val n = uin.read(buf); if (n < 0) break; cout.write(buf, 0, n); count.addAndGet(n.toLong()) }
            cout.flush()
        } catch (_: Exception) { }
        try { up.close() } catch (_: Exception) { }
        t.join(2000)
    }

    /** Opens an HTTP(S) connection for in-app requests (thumbnails, short-link lookup) on the allowed network. */
    fun openConnection(url: String): java.net.HttpURLConnection? {
        val a = policy.allowed.value ?: return null
        return (a.network.openConnection(java.net.URL(url)) as java.net.HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 20_000
        }
    }

    companion object { private const val TAG = "VFProxy" }
}
