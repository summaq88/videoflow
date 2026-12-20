package com.videoflow.pro.net

import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * "Happy Eyeballs" connection racing (RFC 8305), as browsers do: addresses are tried alternating IPv4/IPv6,
 * a new attempt starts every [stagger] ms (or at once when one fails), and the first connection wins.
 * A slow or broken address family therefore costs a quarter second instead of a full timeout per address.
 * The family that won is remembered per host, so later connections try it first.
 */
class HappyEyeballs(
    private val stagger: Long = 250,
    private val attemptTimeoutMs: Int = 6_000,
    private val totalTimeoutMs: Long = 12_000,
) {
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "vf-connect").apply { isDaemon = true } }
    private val preferredV4 = ConcurrentHashMap<String, Boolean>()

    /** Interleaves the families, starting with [firstV4]. */
    fun order(addrs: List<InetAddress>, firstV4: Boolean): List<InetAddress> {
        val (v4, v6) = addrs.partition { it is Inet4Address }
        val a = if (firstV4) v4 else v6
        val b = if (firstV4) v6 else v4
        val out = ArrayList<InetAddress>(addrs.size)
        for (i in 0 until maxOf(a.size, b.size)) { a.getOrNull(i)?.let(out::add); b.getOrNull(i)?.let(out::add) }
        return out
    }

    fun <S : Any> connect(host: String, addrs: List<InetAddress>, preferV4: Boolean, open: (InetAddress, Int) -> S, close: (S) -> Unit): S? {
        if (addrs.isEmpty()) return null
        val list = order(addrs, preferredV4[host] ?: preferV4)
        val winner = AtomicReference<S?>(null)
        val done = CountDownLatch(1)
        val failed = AtomicInteger(0)
        val nextNow = java.util.concurrent.Semaphore(0)
        val over = java.util.concurrent.atomic.AtomicBoolean(false)
        val starter = pool.submit {
            for ((i, a) in list.withIndex()) {
                if (winner.get() != null) break
                pool.execute {
                    try {
                        val s = open(a, attemptTimeoutMs)
                        if (!over.get() && winner.compareAndSet(null, s)) { preferredV4[host] = a is Inet4Address; done.countDown() } else close(s)
                    } catch (e: Exception) {
                        nextNow.release()
                        if (failed.incrementAndGet() == list.size) done.countDown()
                    }
                }
                if (i < list.lastIndex) nextNow.tryAcquire(stagger, TimeUnit.MILLISECONDS)
            }
        }
        done.await(totalTimeoutMs, TimeUnit.MILLISECONDS)
        over.set(true)            // attempts that connect after this point close their socket themselves
        starter.cancel(true)
        return winner.get()
    }
}
