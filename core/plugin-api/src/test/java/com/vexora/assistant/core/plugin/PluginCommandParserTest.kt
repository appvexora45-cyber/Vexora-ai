package com.vexora.assistant.core.plugin

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PluginCommandParserTest {
    private class FakePlugin : BasePlugin {
        override val id = "device_control"
        override val name = "Device Control"
        override val description = "Test plugin"
        override val mode = PluginMode.OFFLINE
        override val inputSchema = mapOf("torch" to PluginInputSchema())
        override suspend fun execute(params: Map<String, Any?>, context: PluginContext) =
            PluginResult.Success("ok")
    }

    private val parser = PluginCommandParser()
    private val plugins = listOf(FakePlugin())

    @Test fun parsesStartByNaturalLanguageName() {
        val command = parser.parse("Device Control chalu karo", plugins)
        assertNotNull(command)
        assertEquals(ProvisionAction.START, command?.action)
        assertEquals("device_control", command?.pluginId)
    }

    @Test fun parsesVoiceAttachToCurrentScreen() {
        val command = parser.parse("attach Device Control to this screen", plugins, InputChannel.VOICE)
        assertNotNull(command)
        assertEquals(ProvisionAction.ATTACH, command?.action)
        assertEquals(HostTargetType.CURRENT_SCREEN, command?.target?.type)
        assertEquals(InputChannel.VOICE, command?.channel)
    }

    @Test fun parsesGenericPluginCommandForSelectionPrompt() {
        val command = parser.parse("plugin start karo", plugins)
        assertNotNull(command)
        assertEquals(ProvisionAction.START, command?.action)
        assertEquals(null, command?.pluginId)
    }

    @Test fun parsesStopAndStatus() {
        assertEquals(ProvisionAction.STOP, parser.parse("stop Device Control", plugins)?.action)
        assertEquals(ProvisionAction.STATUS, parser.parse("plugin status", plugins)?.action)
    }
}
