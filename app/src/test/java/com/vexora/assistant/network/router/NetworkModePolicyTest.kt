package com.vexora.assistant.network.router

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkModePolicyTest {
    private fun snapshot(
        validated: Boolean = true,
        metered: Boolean = false,
        dataSaver: Boolean = false,
        backgroundRestricted: Boolean = false,
        bandwidth: Int? = 10_000,
        signal: Int? = -60,
        latency: Long? = 100
    ) = NetworkSnapshot(validated, true, false, metered, dataSaver, backgroundRestricted, bandwidth, signal, latency)

    @Test fun autoSelectsLowDataOnlineForHealthyValidatedNetwork() {
        assertEquals(NetworkMode.LOW_DATA_ONLINE,
            NetworkModePolicy.decide(snapshot(), NetworkModeOverride.AUTO).mode)
    }

    @Test fun autoFallsBackOfflineWhenInternetIsNotValidated() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(validated = false), NetworkModeOverride.AUTO).mode)
    }

    @Test fun autoFallsBackOfflineForWeakNetwork() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(signal = -118), NetworkModeOverride.AUTO).mode)
    }

    @Test fun autoFallsBackOfflineForHighLatencyOrLowBandwidth() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(latency = 4_000), NetworkModeOverride.AUTO).mode)
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(bandwidth = 100), NetworkModeOverride.AUTO).mode)
    }

    @Test fun respectsDataSaverOnRestrictedMeteredConnection() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(metered = true, dataSaver = true, backgroundRestricted = true), NetworkModeOverride.AUTO).mode)
    }

    @Test fun manualOnlineStillFallsBackWhenInternetIsUnavailable() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(validated = false), NetworkModeOverride.LOW_DATA_ONLINE).mode)
    }

    @Test fun manualOfflineAlwaysWins() {
        assertEquals(NetworkMode.OFFLINE,
            NetworkModePolicy.decide(snapshot(), NetworkModeOverride.OFFLINE).mode)
    }
}
