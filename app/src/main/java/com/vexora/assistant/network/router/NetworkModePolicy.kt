package com.vexora.assistant.network.router

/** User-selected policy. AUTO delegates each request to [AutoNetworkRouter]. */
enum class NetworkModeOverride { AUTO, OFFLINE, LOW_DATA_ONLINE }

enum class NetworkMode { OFFLINE, LOW_DATA_ONLINE }

data class NetworkSnapshot(
    val internetValidated: Boolean,
    val wifiConnected: Boolean,
    val cellularConnected: Boolean,
    val metered: Boolean,
    val dataSaverEnabled: Boolean,
    val appBackgroundDataRestricted: Boolean,
    val downstreamKbps: Int?,
    val signalDbm: Int?,
    val lastRequestLatencyMs: Long?
)

data class NetworkModeDecision(
    val mode: NetworkMode,
    val override: NetworkModeOverride,
    val reason: String,
    val snapshot: NetworkSnapshot
)

data class NetworkRouterThresholds(
    val minimumDownstreamKbps: Int = 256,
    val minimumSignalDbm: Int = -110,
    val maximumLatencyMs: Long = 2_500
)

/** Pure policy seam: unit-testable without Android framework objects. */
object NetworkModePolicy {
    fun decide(
        snapshot: NetworkSnapshot,
        override: NetworkModeOverride,
        thresholds: NetworkRouterThresholds = NetworkRouterThresholds()
    ): NetworkModeDecision {
        val onlinePossible = snapshot.internetValidated
        val weakSignal = snapshot.signalDbm?.let { it < thresholds.minimumSignalDbm } == true
        val lowBandwidth = snapshot.downstreamKbps?.let { it < thresholds.minimumDownstreamKbps } == true
        val highLatency = snapshot.lastRequestLatencyMs?.let { it > thresholds.maximumLatencyMs } == true
        val dataSaverBlocksMetered = snapshot.metered &&
            snapshot.dataSaverEnabled && snapshot.appBackgroundDataRestricted

        val forced = when (override) {
            NetworkModeOverride.OFFLINE -> NetworkMode.OFFLINE
            NetworkModeOverride.LOW_DATA_ONLINE -> if (onlinePossible) NetworkMode.LOW_DATA_ONLINE else NetworkMode.OFFLINE
            NetworkModeOverride.AUTO -> null
        }
        val mode = forced ?: if (
            onlinePossible && !weakSignal && !lowBandwidth && !highLatency && !dataSaverBlocksMetered
        ) NetworkMode.LOW_DATA_ONLINE else NetworkMode.OFFLINE

        val reason = when {
            override == NetworkModeOverride.OFFLINE -> "Manual offline mode"
            override == NetworkModeOverride.LOW_DATA_ONLINE && !onlinePossible -> "Internet unavailable; safe offline fallback"
            override == NetworkModeOverride.LOW_DATA_ONLINE -> "Manual low-data online mode"
            !onlinePossible -> "No validated internet connection"
            dataSaverBlocksMetered -> "Data Saver restricts this metered connection"
            weakSignal -> "Network signal is too weak"
            lowBandwidth -> "Estimated downstream bandwidth is too low"
            highLatency -> "Recent request latency is too high"
            else -> "Validated connection is suitable for low-data requests"
        }
        return NetworkModeDecision(mode, override, reason, snapshot)
    }
}
