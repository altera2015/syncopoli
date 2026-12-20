package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.R
import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.amoradi.syncopoli.data.Settings
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.resume

/** Checks made before an automatic sync. Syncs started in the app skip them, as in the original app. */
object Conditions {
    /** Returns why an automatic sync should not run now, or null if it should. */
    suspend fun blocker(context: Context, s: Settings, external: Boolean = false): String? {
        if (!s.isServerConfigured) return context.getString(R.string.skip_no_server)
        // Scheduled syncs have Wi-Fi and charging enforced by WorkManager constraints. Syncs asked
        // for by other apps ([external]) have no constraints, so the same rules are checked here.
        if (external) {
            if (s.wifiOnly && context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) {
                return context.getString(R.string.skip_not_wifi)
            }
            if (s.chargerOnly && !context.getSystemService(BatteryManager::class.java).isCharging) {
                return context.getString(R.string.skip_not_charging)
            }
        }
        if (s.wifiOnly && s.wifiNameList.isNotEmpty()) {
            val ssid = currentSsid(context)
                ?: return context.getString(R.string.skip_no_wifi_name)
            if (ssid !in s.wifiNameList) return context.getString(R.string.skip_other_wifi, ssid)
        }
        // An external sync goes ahead and reports an unreachable server as a failure, as it always has.
        if (!external && !reachable(s.serverAddress, s.port)) return context.getString(R.string.skip_unreachable, s.serverAddress)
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
