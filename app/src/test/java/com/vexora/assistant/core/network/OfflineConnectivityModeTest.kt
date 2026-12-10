package com.vexora.assistant.core.network

import org.junit.Assert.*
import org.junit.Test

class OfflineConnectivityModeTest {
    @Test fun modeNamesAreExplicitForUiAndLogs() {
        assertEquals("ONLINE", AssistantConnectivityMode.ONLINE.name)
        assertEquals("OFFLINE_FALLBACK", AssistantConnectivityMode.OFFLINE_FALLBACK.name)
    }
}
