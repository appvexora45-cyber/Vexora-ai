package com.vexora.assistant.plugins.security

import com.vexora.assistant.core.plugin.PluginRiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityPluginContractTest {
    @Test
    fun exposesStatusToolsAndMarksAuthenticationAsHighRisk() {
        val tools = SecurityPluginContract.tools.associateBy { it.name }

        assertTrue(tools.containsKey("security_status"))
        assertTrue(tools.containsKey("app_lock_status"))
        assertTrue(tools.containsKey("direct_voice_status"))
        assertEquals(PluginRiskLevel.HIGH, tools["authenticate_device"]?.riskLevel)
    }

    @Test
    fun statusToolsAreSafeToInspectFromPluginsHub() {
        val statusTools = SecurityPluginContract.tools.filter { it.name.endsWith("_status") }

        assertEquals(3, statusTools.size)
        assertTrue(statusTools.all { it.riskLevel == PluginRiskLevel.LOW })
    }
}
