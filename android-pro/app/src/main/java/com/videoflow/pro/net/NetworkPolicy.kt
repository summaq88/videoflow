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
        // Keep mobile data up while Wi-Fi is connected, only when the user chose mobile data only.
        if (newMode == NetMode.MOBILE_ONLY && cellRequest == null) {
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { recompute() }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { nets[network] = caps; recompute() }
                override fun onLost(network: Network) { nets.remove(network); recompute() }
            }
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
            try { cm.requestNetwork(req, cb); cellRequest = cb } catch (e: Exception) { Log.w(TAG, "requestNetwork", e) }
        } else if (newMode != NetMode.MOBILE_ONLY && cellRequest != null) {
            try { cm.unregisterNetworkCallback(cellRequest!!) } catch (_: Exception) { }
            cellRequest = null
        }
        if (changed) Log.i(TAG, "settings changed")
        recompute()
    }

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
