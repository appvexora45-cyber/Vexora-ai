package com.vexora.assistant.network.router

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.Build
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Re-evaluates connectivity before every request. It never performs an active ping:
 * latency is fed back from completed online requests via [recordRequestLatency].
 */
class AutoNetworkRouter(
    context: Context,
    private val thresholds: NetworkRouterThresholds = NetworkRouterThresholds()
) {
    private val appContext = context.applicationContext
    private val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
    private val listeners = CopyOnWriteArraySet<(NetworkModeDecision) -> Unit>()
    @Volatile private var override: NetworkModeOverride = NetworkModeOverride.AUTO
    @Volatile private var lastLatencyMs: Long? = null
    @Volatile private var latestDecision: NetworkModeDecision? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = publish()
        override fun onLost(network: Network) = publish()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = publish()
    }

    fun start() {
        runCatching { connectivity.registerDefaultNetworkCallback(callback) }
        publish()
    }

    fun stop() {
        runCatching { connectivity.unregisterNetworkCallback(callback) }
        listeners.clear()
    }

    fun setOverride(value: NetworkModeOverride) {
        override = value
        publish()
    }

    fun getOverride(): NetworkModeOverride = override

    fun addListener(listener: (NetworkModeDecision) -> Unit) {
        listeners += listener
        listener(evaluateForRequest())
    }

    fun removeListener(listener: (NetworkModeDecision) -> Unit) {
        listeners -= listener
    }

    /** Call immediately before selecting an engine for a user request. */
    fun evaluateForRequest(): NetworkModeDecision {
        val decision = NetworkModePolicy.decide(readSnapshot(), override, thresholds)
        latestDecision = decision
        return decision
    }

    fun currentDecision(): NetworkModeDecision = latestDecision ?: evaluateForRequest()

    /** Feed actual request timing back into the next routing decision. */
    fun recordRequestLatency(durationMs: Long) {
        if (durationMs >= 0) lastLatencyMs = durationMs
        publish()
    }

    private fun publish() {
        val decision = evaluateForRequest()
        listeners.forEach { listener -> runCatching { listener(decision) } }
    }

    @Suppress("DEPRECATION")
    private fun readSnapshot(): NetworkSnapshot {
        val network = connectivity.activeNetwork
        val caps = network?.let(connectivity::getNetworkCapabilities)
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val cellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) != true
        val dataSaver = connectivity.restrictBackgroundStatus ==
            ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        val backgroundRestricted = dataSaver &&
            connectivity.restrictBackgroundStatus != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED
        val downstream = caps?.linkDownstreamBandwidthKbps?.takeIf { it > 0 }
        val signal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            caps?.signalStrength?.takeIf { it != Int.MIN_VALUE && it != 0 }
                ?: (caps?.transportInfo as? WifiInfo)?.rssi?.takeIf { it in -127..0 }
        } else {
            (caps?.transportInfo as? WifiInfo)?.rssi?.takeIf { it in -127..0 }
        }
        return NetworkSnapshot(
            internetValidated = validated,
            wifiConnected = wifi,
            cellularConnected = cellular,
            metered = metered,
            dataSaverEnabled = dataSaver,
            appBackgroundDataRestricted = backgroundRestricted,
            downstreamKbps = downstream,
            signalDbm = signal,
            lastRequestLatencyMs = lastLatencyMs
        )
    }
}
