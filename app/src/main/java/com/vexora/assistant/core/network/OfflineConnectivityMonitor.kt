package com.vexora.assistant.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AssistantConnectivityMode { ONLINE, OFFLINE_FALLBACK }

object ConnectivityModeResolver {
    fun resolve(hasInternetCapability: Boolean, validated: Boolean): AssistantConnectivityMode =
        if (hasInternetCapability && validated) AssistantConnectivityMode.ONLINE else AssistantConnectivityMode.OFFLINE_FALLBACK
}

/** Tracks validated internet access without interrupting voice, camera, screen-share or plugin sessions. */
class OfflineConnectivityMonitor(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val mutableMode = MutableStateFlow(currentMode())
    val mode: StateFlow<AssistantConnectivityMode> = mutableMode.asStateFlow()
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = refresh()
    }

    @Volatile private var registered = false

    fun start() {
        if (registered) return
        registered = true
        refresh()
        runCatching { manager.registerNetworkCallback(NetworkRequest.Builder().build(), callback) }
            .onFailure { Log.w(TAG, "Network callback unavailable; using current connectivity snapshot", it) }
    }

    fun stop() {
        if (!registered) return
        registered = false
        runCatching { manager.unregisterNetworkCallback(callback) }
    }

    fun refresh() {
        val next = currentMode()
        if (mutableMode.value != next) {
            mutableMode.value = next
            Log.i(TAG, "VEXORA connectivity mode: $next")
        }
    }

    private fun currentMode(): AssistantConnectivityMode {
        val network = manager.activeNetwork ?: return AssistantConnectivityMode.OFFLINE_FALLBACK
        val capabilities = manager.getNetworkCapabilities(network) ?: return AssistantConnectivityMode.OFFLINE_FALLBACK
        val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val internet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        return ConnectivityModeResolver.resolve(internet, validated)
    }

    companion object { private const val TAG = "VEXORA-Network" }
}
