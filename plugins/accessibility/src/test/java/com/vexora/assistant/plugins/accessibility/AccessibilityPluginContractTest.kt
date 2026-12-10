package com.vexora.assistant.plugins.accessibility

import com.vexora.assistant.core.plugin.PluginRiskLevel
import org.junit.Assert.*
import org.junit.Test

class AccessibilityPluginContractTest {
    @Test fun screenMutationsAreHighRiskAndNavigationIsMedium() {
        val plugin = AccessibilityAutomationPlugin()
        assertEquals(PluginRiskLevel.HIGH, plugin.tools.first { it.name == "tap_text" }.riskLevel)
        assertEquals(PluginRiskLevel.HIGH, plugin.tools.first { it.name == "type_text" }.riskLevel)
        assertEquals(PluginRiskLevel.MEDIUM, plugin.tools.first { it.name == "navigate_back" }.riskLevel)
    }
}
