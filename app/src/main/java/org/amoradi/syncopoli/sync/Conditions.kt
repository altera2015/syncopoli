package org.amoradi.syncopoli.sync

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.amoradi.syncopoli.data.Settings
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.resume

/** Checks made before an automatic sync. Manual syncs skip them, as in the original app. */
object Conditions {
    /** Returns why an automatic sync should not run now, or null if it should. */
    suspend fun blocker(context: Context, s: Settings): String? {
        if (!s.isServerConfigured) return "No server set up"
        // Wi-Fi and charging are enforced by WorkManager constraints; only the network name is checked here.
        if (s.wifiOnly && s.wifiNameList.isNotEmpty()) {
            val ssid = currentSsid(context)
                ?: return "Can't read the Wi-Fi network name: allow location access in Settings"
            if (ssid !in s.wifiNameList) return "Connected to \"$ssid\", not a listed network"
        }
        if (!reachable(s.serverAddress, s.port)) return "Server ${s.serverAddress} isn't reachable"
        return null
    }

    suspend fun reachable(host: String, port: Int, timeoutMs: Int = 4000): Boolean = withContext(Dispatchers.IO) {
        try {
            Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** The current Wi-Fi network name, or null when not on Wi-Fi or not allowed to read it. */
    @SuppressLint("MissingPermission")
    suspend fun currentSsid(context: Context): String? {
        val raw: String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            var cb: ConnectivityManager.NetworkCallback? = null
            try {
                withTimeoutOrNull(3000) {
                    suspendCancellableCoroutine { cont ->
                        val callback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                                val info = caps.transportInfo as? WifiInfo ?: return
                                if (cont.isActive) cont.resume(info.ssid)
                            }
                        }
                        cb = callback
                        val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
                        cm.registerNetworkCallback(req, callback)
                    }
                }
            } finally {
                cb?.let { cm.unregisterNetworkCallback(it) }
            }
        } else {
            @Suppress("DEPRECATION")
            context.applicationContext.getSystemService(WifiManager::class.java).connectionInfo?.ssid
        }
        val ssid = raw?.removeSurrounding("\"")
        return ssid?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
    }
}
