package com.vexora.assistant.core.network

import org.junit.Assert.*
import org.junit.Test

class OfflineConnectivityModeTest {
    @Test fun validatedInternetSelectsOnlineMode() {
        assertEquals(AssistantConnectivityMode.ONLINE, ConnectivityModeResolver.resolve(true, true))
    }

    @Test fun missingOrUnvalidatedInternetSelectsFallbackMode() {
        assertEquals(AssistantConnectivityMode.OFFLINE_FALLBACK, ConnectivityModeResolver.resolve(false, false))
        assertEquals(AssistantConnectivityMode.OFFLINE_FALLBACK, ConnectivityModeResolver.resolve(true, false))
    }
}
