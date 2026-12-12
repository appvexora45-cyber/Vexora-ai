package com.vexora.assistant.network.router

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkModePolicyTest {
    private fun snapshot(
        validated: Boolean = true,
        downstream: Int? = 10_000,
        latency: Long? = 100,
        dataSaver: Boolean = false,
        restricted: Boolean = false
    ) = NetworkSnapshot(
        internetValidated = validated,
        wifiConnected = true,
        cellularConnected = false,
        metered = false,
        dataSaverEnabled = dataSaver,
        appBackgroundDataRestricted = restricted,
        downstreamKbps = downstream,
        signalDbm = -60,
        lastRequestLatencyMs = latency
    )

    @Test fun noValidatedInternetRoutesOffline() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(validated = false), NetworkModeOverride.AUTO).mode)
    }

    @Test fun slowBandwidthRoutesOfflineInAutoMode() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(downstream = 100), NetworkModeOverride.AUTO).mode)
    }

    @Test fun manualOfflineAlwaysWins() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(), NetworkModeOverride.OFFLINE).mode)
    }

    @Test fun validatedHealthyConnectionAllowsLowDataOnline() {
        assertEquals(NetworkMode.LOW_DATA_ONLINE,
            NetworkModePolicy.decide(snapshot(), NetworkModeOverride.AUTO).mode)
    }

    @Test fun manualLowDataOnlineUsesValidatedNetwork() {
        assertEquals(NetworkMode.LOW_DATA_ONLINE,
            NetworkModePolicy.decide(snapshot(), NetworkModeOverride.LOW_DATA_ONLINE).mode)
    }

    @Test fun manualLowDataOnlineFallsBackOfflineWithoutInternet() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(validated = false), NetworkModeOverride.LOW_DATA_ONLINE).mode)
    }
}
