package com.vexora.assistant.plugins.hub

import com.vexora.assistant.core.plugin.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PluginHubControllerTest {
    private class FakePlugin(override val id: String = "test.fake") : VexoraPlugin {
        override val name = "Test Plugin"
        override val icon = "test-icon"
        override val category = PluginCategory.PHONE
        override val description = "A plugin used by hub tests"
        override val permissions = listOf(
            PluginPermission("Camera", "android.permission.CAMERA", true, "Camera access")
        )
        override val tools = listOf(PluginTool("ping", "Safe test", riskLevel = PluginRiskLevel.LOW))
        var enabledCalls = 0
        var disabledCalls = 0

        override suspend fun onEnable() { enabledCalls++ }
        override suspend fun onDisable() { disabledCalls++ }

        override suspend fun execute(
            toolName: String,
            arguments: Map<String, String>,
            context: PluginExecutionContext
        ) = PluginResult.Success("pong")
    }

    @Test
    fun hubListsOnlyRegisteredPluginsAndTheirMetadata() {
        val registry = PluginRegistry()
        val plugin = FakePlugin()
        registry.register(plugin)
        val hub = PluginHubController(registry)

        assertEquals(listOf(plugin), hub.plugins())
        assertEquals("test.fake", hub.plugins().single().id)
        assertEquals("Test Plugin", hub.plugins().single().name)
        assertEquals("Camera", hub.plugins().single().permissions.single().name)
        assertEquals("ping", hub.plugins().single().tools.single().name)
        assertTrue(hub.isEnabled("test.fake"))
    }

    @Test
    fun toggleCallsPluginLifecycleAndUpdatesHubState() = runBlocking {
        val registry = PluginRegistry()
        val plugin = FakePlugin()
        registry.register(plugin)
        val hub = PluginHubController(registry)

        assertTrue(hub.setEnabled("test.fake", false))
        assertFalse(hub.isEnabled("test.fake"))
        assertEquals(1, plugin.disabledCalls)

        assertTrue(hub.setEnabled("test.fake", true))
        assertTrue(hub.isEnabled("test.fake"))
        assertEquals(1, plugin.enabledCalls)
    }

    @Test
    fun disabledPluginIsBlockedBySharedRegistryExecution() = runBlocking {
        val registry = PluginRegistry()
        val plugin = FakePlugin()
        registry.register(plugin)
        val hub = PluginHubController(registry)
        assertTrue(hub.setEnabled("test.fake", false))
        val result = registry.executeSafely("test.fake", "ping", emptyMap(), PluginExecutionContext(android.test.mock.MockContext()))
        assertTrue(result is PluginResult.Failure)
        assertEquals("PLUGIN_DISABLED", (result as PluginResult.Failure).code)
    }

    @Test
    fun unknownPluginCannotBeEnabled() = runBlocking {
        val hub = PluginHubController(PluginRegistry())
        assertFalse(hub.setEnabled("missing", true))
        assertFalse(hub.isEnabled("missing"))
    }
}
