package com.vexora.assistant.core.plugin

import org.junit.Assert.*
import org.junit.Test

class PluginRegistryTest {
    private class FakePlugin(override val id: String) : VexoraPlugin {
        override val name = "Fake"
        override val icon = "test"
        override val category = PluginCategory.PHONE
        override val description = "Test plugin"
        override val permissions = emptyList<PluginPermission>()
        override val tools = listOf(PluginTool("ping", "Test ping"))

        override suspend fun execute(
            toolName: String,
            arguments: Map<String, String>,
            context: PluginExecutionContext
        ) = PluginResult.Success("pong")
    }

    @Test fun registerAndFindPlugin() {
        val registry = PluginRegistry()
        val plugin = FakePlugin("test.fake")
        registry.register(plugin)
        assertSame(plugin, registry.find("test.fake"))
        assertEquals(1, registry.all().size)
    }

    @Test fun unregisterPlugin() {
        val registry = PluginRegistry()
        registry.register(FakePlugin("test.fake"))
        assertNotNull(registry.unregister("test.fake"))
        assertNull(registry.find("test.fake"))
    }

    @Test(expected = IllegalStateException::class)
    fun duplicateIdIsRejected() {
        val registry = PluginRegistry()
        registry.register(FakePlugin("test.fake"))
        registry.register(FakePlugin("test.fake"))
    }

    @Test fun enabledStateIsSharedAndCanBeToggled() {
        val registry = PluginRegistry()
        registry.register(FakePlugin("test.fake"))
        assertTrue(registry.isEnabled("test.fake"))
        assertTrue(registry.setEnabledState("test.fake", false))
        assertFalse(registry.isEnabled("test.fake"))
        assertTrue(registry.setEnabledState("test.fake", true))
        assertTrue(registry.isEnabled("test.fake"))
    }

    @Test fun pluginToolsAreDiscoverable() {
        val registry = PluginRegistry()
        registry.register(FakePlugin("test.fake"))
        assertEquals("ping", registry.tools().single().second.name)
    }
}
