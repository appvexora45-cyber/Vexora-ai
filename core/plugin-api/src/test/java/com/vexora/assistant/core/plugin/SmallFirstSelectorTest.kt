package com.vexora.assistant.core.plugin

import org.junit.Assert.assertEquals
import org.junit.Test

class SmallFirstSelectorTest {
    private val selector = SmallFirstSelector()

    @Test fun offlineAlwaysSelectsSmall() {
        val result = selector.select(RuntimeSignals(NetworkQuality.OFFLINE), DetailNeed.DETAILED)
        assertEquals(SizeTier.SMALL, result.tier)
        assertEquals(RuntimeMode.OFFLINE, result.mode)
    }

    @Test fun fullRequiresExplicitDetailAndHealthyResources() {
        val signals = RuntimeSignals(NetworkQuality.FAST, batteryPercent = 90, availableMemoryPercent = 80, dailyDataRemainingPercent = 90)
        assertEquals(SizeTier.SMALL, selector.select(signals).tier)
        assertEquals(SizeTier.FULL, selector.select(signals, DetailNeed.DETAILED).tier)
    }

    @Test fun lowBatteryOverridesDetailedRequest() {
        val signals = RuntimeSignals(NetworkQuality.FAST, batteryPercent = 10, availableMemoryPercent = 80)
        assertEquals(SizeTier.SMALL, selector.select(signals, DetailNeed.DETAILED).tier)
    }

    @Test fun normalDetailOnNormalNetworkSelectsMedium() {
        assertEquals(SizeTier.MEDIUM, selector.select(RuntimeSignals(NetworkQuality.NORMAL), DetailNeed.NORMAL).tier)
    }
}
