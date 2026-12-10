package com.vexora.assistant.core.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VexoraPluginRegistryTest {
    private class TestPlugin(
        override val id: String,
        override val displayName: String
    ) : VexoraPlugin

    @Test
    fun registerAndFindPlugin() {
        val registry = VexoraPluginRegistry()
        val plugin = TestPlugin("voice", "Voice")

        registry.register(plugin)

        assertEquals(plugin, registry.find("voice"))
        assertEquals(1, registry.all().size)
    }

    @Test
    fun registeringSameIdReplacesPreviousPlugin() {
        val registry = VexoraPluginRegistry()
        registry.register(TestPlugin("voice", "Old Voice"))
        val replacement = TestPlugin("voice", "New Voice")

        registry.register(replacement)

        assertEquals(replacement, registry.find("voice"))
        assertEquals(1, registry.all().size)
    }

    @Test
    fun unknownPluginReturnsNull() {
        val registry = VexoraPluginRegistry()

        assertNull(registry.find("missing"))
    }

    @Test
    fun registryStartsEmpty() {
        val registry = VexoraPluginRegistry()

        assertNotNull(registry.all())
        assertEquals(0, registry.all().size)
    }
}
