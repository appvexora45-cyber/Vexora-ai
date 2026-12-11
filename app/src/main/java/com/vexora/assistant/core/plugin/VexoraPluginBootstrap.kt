package com.vexora.assistant.core.plugin

import android.content.Context
import com.vexora.assistant.plugins.torch.TorchPlugin
import com.vexora.assistant.plugins.security.SecurityPlugin
import com.vexora.assistant.plugins.phonecall.PhoneCallPlugin
import com.vexora.assistant.plugins.sms.SmsPlugin
import com.vexora.assistant.plugins.applauncher.AppLauncherPlugin
import com.vexora.assistant.plugins.accessibility.AccessibilityAutomationPlugin
import com.vexora.assistant.plugins.deviceactions.DeviceActionsPlugin
import com.vexora.assistant.plugins.presence.AssistantPresencePlugin
import com.vexora.assistant.plugins.persona.PersonaPlugin
import com.vexora.assistant.plugins.media.CreativeMediaPlugin
import com.vexora.assistant.plugins.vision.VisionPlugin
import com.vexora.assistant.diagnostics.DeviceReadinessPlugin
import com.vexora.assistant.plugins.recorder.RecorderVexoraPlugin
import com.vexora.assistant.plugins.reminder.ReminderVexoraPlugin

object VexoraPluginBootstrap {
    fun create(context: Context): PluginRegistry = PluginRegistry().apply {
        val app = context.applicationContext
        register(TorchPlugin(app))
        register(SecurityPlugin(app))
        register(PhoneCallPlugin(app))
        register(SmsPlugin(app))
        register(AppLauncherPlugin(app))
        register(DeviceActionsPlugin(app))
        register(AccessibilityAutomationPlugin())
        register(AssistantPresencePlugin(app))
        register(PersonaPlugin())
        register(CreativeMediaPlugin())
        register(VisionPlugin(app))
        register(DeviceReadinessPlugin(app))
        register(RecorderVexoraPlugin(app))
        register(ReminderVexoraPlugin(app))
    }
}
