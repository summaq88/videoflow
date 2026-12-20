package com.videoflow.pro.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.videoflow.pro.data.NetMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/** The network a request is allowed to use right now, or null when the chosen connection type is unavailable. */
data class AllowedNetwork(val network: Network, val transport: Transport, val roaming: Boolean)

enum class Transport { WIFI, CELLULAR, OTHER }

/**
 * Tracks Wi-Fi and mobile networks and decides which one VideoFlow may use for the current setting:
 *  - Wi-Fi only:   only a Wi-Fi network, never mobile data (even if Wi-Fi drops)
 *  - Mobile only:  only a cellular network, requested explicitly so it stays up while Wi-Fi is connected
 *  - Both:         the system default network
 * Roaming cellular networks are refused unless roaming is allowed.
 */
class NetworkPolicy(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val nets = ConcurrentHashMap<Network, NetworkCapabilities>()
    @Volatile private var defaultNet: Network? = null
    @Volatile private var mode: NetMode = NetMode.WIFI_ONLY
    @Volatile private var allowRoaming = false
    private var cellRequest: ConnectivityManager.NetworkCallback? = null

    private val _allowed = MutableStateFlow<AllowedNetwork?>(null)
    val allowed: StateFlow<AllowedNetwork?> = _allowed.asStateFlow()

    private val tracker = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { nets[network] = caps; recompute() }
        override fun onLost(network: Network) { nets.remove(network); recompute() }
        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) { recompute() }
    }
    private val defaultTracker = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { defaultNet = network; recompute() }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { defaultNet = network; nets[network] = caps; recompute() }
        override fun onLost(network: Network) { if (defaultNet == network) defaultNet = null; recompute() }
    }

    init {
        val any = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        try { cm.registerNetworkCallback(any, tracker) } catch (e: Exception) { Log.w(TAG, "register", e) }
        try { cm.registerDefaultNetworkCallback(defaultTracker) } catch (e: Exception) { Log.w(TAG, "registerDefault", e) }
    }

    fun configure(newMode: NetMode, roaming: Boolean) {
        val changed = newMode != mode || roaming != allowRoaming
        mode = newMode; allowRoaming = roaming
        syncCellRequest()
        if (changed) Log.i(TAG, "settings changed")
        recompute()
    }

    // ---- Mobile data alongside Wi-Fi -------------------------------------------------------------------------
    // YouTube's "confirm you're not a bot" block is tied to the public address of a connection. Mobile data has a
    // different address, so VideoFlow can bring mobile data up next to a blocked Wi-Fi (Android keeps both alive
    // while the request is held) – automatically in "Wi-Fi and mobile data" mode, or when the user taps
    // "Use mobile data" on a failed download.
    private var cellUsers = 0
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val dropCell = Runnable { synchronized(this) { syncCellRequest() } }

    @Synchronized private fun syncCellRequest() {
        val need = mode == NetMode.MOBILE_ONLY || cellUsers > 0
        if (need && cellRequest == null) {
            main.removeCallbacks(dropCell)
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { recompute() }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { nets[network] = caps; recompute() }
                override fun onLost(network: Network) { nets.remove(network); recompute() }
            }
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
            try { cm.requestNetwork(req, cb); cellRequest = cb } catch (e: Exception) { Log.w(TAG, "requestNetwork", e) }
        } else if (!need && cellRequest != null) {
            try { cm.unregisterNetworkCallback(cellRequest!!) } catch (_: Exception) { }
            cellRequest = null
        }
    }

    /** Keeps mobile data up for a request that must use it. Pair with [releaseCell]. */
    @Synchronized fun acquireCell() { cellUsers++; main.removeCallbacks(dropCell); syncCellRequest() }

    /** Lets mobile data go 90 s after the last user (so analysis and the download that follows share one address). */
    @Synchronized fun releaseCell() {
        cellUsers = (cellUsers - 1).coerceAtLeast(0)
        if (cellUsers == 0) { main.removeCallbacks(dropCell); main.postDelayed(dropCell, 90_000) }
    }

    /** The usable mobile network now (roaming only if allowed), whatever the network mode. */
    fun cellNetwork(): AllowedNetwork? = nets.entries.filter { usable(it.value) && transportOf(it.value) == Transport.CELLULAR }
        .map { AllowedNetwork(it.key, Transport.CELLULAR, !it.value.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)) }
        .firstOrNull { allowRoaming || !it.roaming }

    suspend fun awaitCell(timeoutMs: Long): AllowedNetwork? {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            recompute()
            cellNetwork()?.let { return it }
            if (System.currentTimeMillis() > end) return null
            kotlinx.coroutines.delay(250)
        }
    }

    /** Automatic switch to mobile data when Wi-Fi is blocked: only in "Wi-Fi and mobile data" mode. */
    val autoCellFallback get() = mode == NetMode.ANY

    val currentMode get() = mode

    private fun transportOf(c: NetworkCapabilities) = when {
        c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.WIFI
        c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Transport.CELLULAR
        else -> Transport.OTHER
    }

    private fun usable(c: NetworkCapabilities) = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)

    @Synchronized
    fun recompute() {
        // Refresh capabilities directly (callbacks can lag behind).
        for (n in nets.keys.toList()) {
            val c = try { cm.getNetworkCapabilities(n) } catch (_: Exception) { null }
            if (c == null) nets.remove(n) else nets[n] = c
        }
        if (cellRequest != null) {
            // A requested mobile network may not be in the list yet.
            try { cm.allNetworks.forEach { n -> if (!nets.containsKey(n)) cm.getNetworkCapabilities(n)?.let { nets[n] = it } } } catch (_: Exception) { }
        }
        val choice: AllowedNetwork? = when (mode) {
            NetMode.WIFI_ONLY -> nets.entries.filter { usable(it.value) && transportOf(it.value) == Transport.WIFI }
                .sortedByDescending { it.value.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) }
                .firstOrNull()?.let { AllowedNetwork(it.key, Transport.WIFI, false) }
            NetMode.MOBILE_ONLY -> nets.entries.filter { usable(it.value) && transportOf(it.value) == Transport.CELLULAR }
                .map { AllowedNetwork(it.key, Transport.CELLULAR, !it.value.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)) }
                .firstOrNull { allowRoaming || !it.roaming }
            NetMode.ANY -> {
                val d = defaultNet ?: try { cm.activeNetwork } catch (_: Exception) { null }
                val c = d?.let { nets[it] ?: try { cm.getNetworkCapabilities(it) } catch (_: Exception) { null } }
                if (d == null || c == null || !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) null
                else {
                    val t = transportOf(c)
                    val roam = t == Transport.CELLULAR && !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
                    if (roam && !allowRoaming) null else AllowedNetwork(d, t, roam)
                }
            }
        }
        if (_allowed.value != choice) {
            Log.i(TAG, "mode=$mode allowed=${choice?.transport} roaming=${choice?.roaming}")
            _allowed.value = choice
        }
    }

    suspend fun awaitAllowed(timeoutMs: Long): AllowedNetwork? {
        recompute()
        _allowed.value?.let { return it }
        return withTimeoutOrNull(timeoutMs) { allowed.filterNotNull().first() }
    }

    companion object { private const val TAG = "VFNet" }
}
